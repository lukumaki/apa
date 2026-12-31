package gr.apa.assistant.core

import gr.apa.assistant.ava.Contact
import java.time.ZonedDateTime

data class Caller(val name: String?, val number: String)
data class Missed(val who: Caller, val time: String, val date: Long = 0L) // date: epoch ms of the call
data class Notice(val app: String, val text: String)

sealed interface Event {
    data object Woke : Event
    data class Heard(val text: String) : Event
    data object HeardNothing : Event
    data object ListenFailed : Event // the recognizer could not listen: not the same as silence
    data class IncomingCall(val who: Caller) : Event
    data object CallEnded : Event
    data object CallActive : Event // a call was answered or placed, by any means
    data object TvFailed : Event // the station question that follows is not asked
    data object RemoteFailed : Event // no number was read: nothing is asked about it
    data object NoRequest : Event // no connection request could be accepted
    data class StationMissing(val name: String) : Event // not among the favourites
    data class Sms(val from: Caller, val body: String) : Event
}

sealed interface Effect {
    // sms: must be spoken to the end; if cut off it goes back through hold().
    data class Say(val text: String, val sms: Boolean = false) : Effect
    data class Listen(val timeoutMs: Long = 8000) : Effect
    data class Dial(val number: String) : Effect
    data object Answer : Effect
    data object Reject : Effect
    data object OpenAssistant : Effect // last: nothing of ours may follow into its microphone
    data object StopMedia : Effect
    data object PauseMedia : Effect
    data object ResumeMedia : Effect
    data object OpenTv : Effect // what follows waits until the favourites are on screen
    data object ReadRemoteId : Effect // opens AnyDesk and says the number of this device
    data object AcceptRemote : Effect // last: presses accept in AnyDesk and Android once a request shows
    data class PlayStation(val name: String) : Effect // last: nothing of ours may talk over it
}

const val NOT_DONE = "Η κλήση δεν έγινε."

const val HELP_WAIT_MS = 4000L // to say stop before a help call

private const val STATION_TRIES = 3
private const val REMOTE_ASK = "Εάν χρειάζεται να επαναλάβω τον αριθμό σύνδεσης, πες επανάληψη, " +
    "αλλιώς περιμένω να μου πεις σύνδεση, για να την αποδεχτώ."
private const val REMOTE_WAITS = 6 // listening windows left silent, or talk not meant for APA
private const val REMOTE_LATER = "Όταν έρθει το αίτημα, πάτα δύο φορές και πες σύνδεση."
private const val NO_REQUEST = "Δεν μπόρεσα να αποδεχτώ σύνδεση. Πες σύνδεση για νέα προσπάθεια."

private val numberWords = listOf("ένα", "δύο", "τρία") // the choices parse() understands

// A name like this often holds a note (ID, tax or insurance number, PIN) instead of a phone number.
private val NOTE_WORDS = listOf(
    "αμκα", "αφμ", "ικα", "αδτ", "ταυτότητα", "πιν", "pin", "κωδικός", "κωδικοί", "password",
    "λογαριασμός", "iban", "κάρτα", "μέγεθος", "γενέθλια",
).map(::plain).toSet()

// The number already has a phone shape; under a note-like name the number is read out before the answer.
private fun confirmQuestion(c: Contact): String {
    val note = '#' in c.displayName || plain(c.displayName).split(" ").any { it in NOTE_WORDS }
    val number = if (note) " Προσοχή, ίσως δεν είναι τηλέφωνο. Ο αριθμός είναι: ${spaceDigits(c.phoneNumber)}." else ""
    return "Να καλέσω: ${c.displayName};$number Πες ναι ή όχι."
}

// Words that may come with the spoken type: "στο κινητό", "το σπίτι".
private val TYPE_FILLERS = listOf("στο", "στον", "στη", "στην", "το", "τον", "τη", "την", "τηλέφωνο").map(::plain).toSet()

private val ORDINALS = listOf("πρώτο", "δεύτερο", "τρίτο", "τέταρτο", "πέμπτο", "έκτο")

// Each number as it is said: its type, and which one when a type comes twice.
private fun spokenTypes(numbers: List<PhoneNumber>): List<String> = numbers.mapIndexed { i, n ->
    if (numbers.count { it.label == n.label } == 1) return@mapIndexed n.label
    val nth = numbers.take(i).count { it.label == n.label }
    // shortcut: past six of one type the last digits are said instead
    "${ORDINALS.getOrNull(nth) ?: spaceDigits(n.number.takeLast(4))} ${n.label}"
}

private sealed interface State {
    data object Idle : State
    // A question waiting for an answer; it is repeated once.
    sealed class Pending(val question: String) : State { var repeated = false }
    class Command : Pending("Δεν σε άκουσα. Πες το ξανά.")
    // help: an offer of the next helper. rest: helpers still to offer after this call.
    class Confirm(val c: Contact, val rest: List<Contact> = emptyList(), val help: Boolean = false) :
        Pending(confirmQuestion(c))
    class Choose(val all: List<Contact>) : Pending(
        "Ποιον να καλέσω; " + all.indices.joinToString(" ") { "Πες ${numberWords[it]} για: ${all[it].displayName}." }
    )
    class ChooseNumber(val c: Contact) : Pending(
        "Σε ποιον αριθμό να καλέσω: ${c.displayName}; " + spokenTypes(c.numbers).joinToString(" ") { "$it;" }
    )
    class Incoming(who: Caller) : Pending("Σε καλεί: ${spokenCaller(who)}. Να απαντήσω;")
    class Station : Pending("Πες μου ποιον σταθμό να επιλέξω.")
    class Remote : Pending("Πες επανάληψη ή σύνδεση.") { var waits = 0 }
    // Not a question: anything but stop or no dials, silence included.
    class HelpCountdown(val helpers: List<Contact>) : State { var failures = 0 }
}

// Not thread safe: call from the main thread only.
class Dialog(
    private val book: ContactBook,
    private val missed: () -> List<Missed>,
    private val helpers: () -> List<Contact>,
    private val now: () -> ZonedDateTime = ZonedDateTime::now,
    private val notices: () -> List<Notice> = { emptyList() },
    private val seenUntil: () -> Long = { -1L }, // newest missed call already read aloud (epoch ms)
    private val markSeen: (Long) -> Unit = {},
) {
    private var state: State = State.Idle
    private var inCall = false
    private var ringing: Caller? = null // an incoming call, until answered or ended
    private var helpRest = emptyList<Contact>()
    private var stationMisses = 0
    private var remoteOpen = false // "επανάληψη" and "σύνδεση" mean something only then
    private val queuedSms = mutableListOf<Effect>()
    private var dialled: Contact? = null // of the last Dial effect
    private var helpAction: Effect? = null // a help call's Dial or Answer that has not run yet
    private var unsaidDrop = false // a dial was dropped and the user has not been told

    val helpCountdown get() = state is State.HelpCountdown

    private val quiet get() = state == State.Idle && !inCall && ringing == null

    // SMS speech that was cut off or could not start yet; it goes first in line.
    fun hold(sms: List<Effect>) { queuedSms.addAll(0, sms) }

    fun release(): List<Effect> = if (quiet) takeSms() else emptyList()

    // The "APA is off" warning waits and survives being cut off like an SMS; only one is ever kept.
    fun warn(text: String) {
        val say = Effect.Say(text, sms = true)
        queuedSms.remove(say)
        queuedSms.add(say)
    }

    // A help call is about to be placed or a ring answered for it: a new ring must not cancel it.
    val helpPending get() = helpAction != null

    // The service has run the pending phone action, whatever came of it.
    fun actionRun() {
        helpAction = null
    }

    // The pending Dial was dropped for another call: said with its announcement or at a call's end,
    // never into a call that has just become active. A helper not called stays first in line.
    fun dialDropped() {
        if (helpAction is Effect.Dial) keepHelper()
        helpAction = null
        unsaidDrop = true
    }

    // The Dial is due. null: place it. Otherwise these replace it, as it is never placed over a ring.
    // A help call answers the ring instead, so the user can be heard, and offers the helper afterwards.
    fun insteadOfDial(phoneRings: Boolean): List<Effect>? {
        if (!phoneRings) return null
        if (helpAction !is Effect.Dial) return emptyList<Effect>().also { dialDropped() }
        keepHelper()
        helpAction = Effect.Answer
        return listOf(Effect.Say("Χτυπάει το τηλέφωνο. Απαντώ, για να σε ακούσουν."), Effect.Answer)
    }

    private fun keepHelper() {
        helpRest = listOfNotNull(dialled) + helpRest
    }

    fun on(e: Event): List<Effect> {
        // While a help Dial waits to run, a ring that ends changes nothing: the helper is still called.
        val dialWaits = e == Event.CallEnded && helpAction is Effect.Dial
        // Waking also leaves the call, in case its CallEnded never arrives.
        if (e == Event.Woke || (e == Event.CallEnded && !dialWaits)) inCall = false
        if (e is Event.IncomingCall) ringing = e.who
        // An answer that fails leaves the call ringing, so only the real state ends the ring.
        if (e == Event.CallEnded || e == Event.CallActive) ringing = null
        if (e == Event.CallActive) inCall = true
        if (e == Event.Woke || e == Event.CallActive) helpAction = null
        val fx = if (dialWaits) emptyList() else handle(e)
        if (fx.any { it is Effect.Dial || it == Effect.Answer }) inCall = true
        // Held SMS wait: they must not be read into the assistant.
        val plays = fx.any { it == Effect.OpenAssistant || it is Effect.PlayStation }
        val out = if (plays) fx else fx + release()
        if (!unsaidDrop || (e !is Event.IncomingCall && e != Event.CallEnded)) return out
        if (state is State.HelpCountdown || helpAction != null) return out // nothing may cut into help
        unsaidDrop = false
        return listOf(Effect.Say(NOT_DONE)) + out
    }

    private fun handle(e: Event): List<Effect> = when (e) {
        // A wake must not end the countdown: only an answer or a call does.
        Event.Woke -> if (state is State.HelpCountdown) emptyList() else {
            // While it rings, waking is the way back to answer or reject; a helper offer is kept.
            ringing?.let { ask(State.Incoming(it)) } ?: run {
                helpRest = emptyList()
                state = State.Command()
                listOf(Effect.Listen()) // listen first: held messages follow the exchange
            }
        }
        is Event.Heard -> answer(parse(e.text))
        Event.HeardNothing -> answer(null)
        // In the countdown a failure is not silence: a stop that was not heard must not end in a call.
        Event.ListenFailed -> (state as? State.HelpCountdown)?.let(::helpListenFailed) ?: answer(null)
        // Nothing talks over a help call being started: the Dial step deals with the ring.
        is Event.IncomingCall -> if (state is State.HelpCountdown || helpPending) emptyList() else {
            // An offer of a helper is made again after this call.
            (state as? State.Confirm)?.takeIf { it.help }?.let { helpRest = listOf(it.c) + it.rest }
            ask(State.Incoming(e.who))
        }
        Event.CallEnded ->
            if (state is State.Incoming) end("Η κλήση τελείωσε.") + offerNextHelper() else offerNextHelper()
        // No question or countdown may be answered into a call. Helpers are offered after it.
        Event.CallActive -> emptyList<Effect>().also {
            (state as? State.HelpCountdown)?.let { helpRest = it.helpers }
            state = State.Idle
        }
        Event.TvFailed -> emptyList<Effect>().also { if (state is State.Station) state = State.Idle }
        Event.RemoteFailed -> emptyList<Effect>().also { if (state is State.Remote) state = State.Idle }
        Event.NoRequest -> if (state == State.Idle && remoteOpen) ask(State.Remote(), NO_REQUEST) else emptyList()
        is Event.StationMissing -> {
            val missed = "Δεν βρήκα τον σταθμό ${e.name} στα αγαπημένα."
            if (state != State.Idle) emptyList()
            else if (++stationMisses < STATION_TRIES) ask(State.Station(), "$missed Πες ξανά τον σταθμό.")
            else end(missed)
        }
        // SMS text is only ever spoken, never parsed.
        is Event.Sms -> {
            queuedSms += Effect.Say("Μήνυμα από ${spokenCaller(e.from)}: ${spokenSms(e.body)}", sms = true)
            emptyList()
        }
    }

    private fun offerNextHelper(): List<Effect> {
        val next = helpRest.firstOrNull() ?: return emptyList()
        val rest = helpRest.drop(1)
        helpRest = emptyList()
        return ask(State.Confirm(next, rest, help = true))
    }

    private fun takeSms(): List<Effect> = queuedSms.toList().also { queuedSms.clear() }

    // null means nothing was heard.
    private fun answer(said: Command?): List<Effect> {
        if (state is State.HelpCountdown && (said == Command.Stop || said == Command.No)) {
            val done = end(if (said == Command.Stop) "Σταμάτησα." else "Ακυρώθηκε.")
            return done + askRinging()
        }
        if (said == Command.Stop) {
            remoteOpen = false
            return end("Σταμάτησα.") + Effect.StopMedia
        }
        // A ringing call is left ringing: the Dial step answers it.
        if (said == Command.Help && state !is State.HelpCountdown) return startHelp()
        // Not over a ring question or a running help countdown.
        if (said is Command.Emergency && state !is State.Incoming && state !is State.HelpCountdown) {
            return startEmergency(said.service)
        }
        return when (val s = state) {
            State.Idle -> emptyList()
            is State.Command -> when (said) {
                null -> repeat(s)
                is Command.Unknown -> repeat(s, "Αυτό δεν μπορώ να το κάνω ακόμη. Πες κάτι άλλο.")
                Command.No -> end("Ακυρώθηκε.")
                else -> command(said)
            }
            is State.Confirm -> when (said) {
                Command.Yes -> dial(s.c, s.rest, s.help)
                Command.No -> end("Ακυρώθηκε.")
                else -> repeat(s)
            }
            is State.Choose -> {
                val chosen = (said as? Command.Choice)?.let { s.all.getOrNull(it.index) }
                when {
                    chosen != null -> confirmCall(chosen)
                    said == Command.No -> end("Ακυρώθηκε.")
                    else -> repeat(s)
                }
            }
            is State.ChooseNumber -> {
                val numbers = s.c.numbers
                val index = (said as? Command.Unknown)?.let { u ->
                    var type = plain(u.text).split(" ").filterNot { it in TYPE_FILLERS }.joinToString(" ")
                    if (type == plain("δουλειά")) type = plain("εργασία")
                    // Two of a type and no "first" or "second": ask again, never guess.
                    spokenTypes(numbers).indices.singleOrNull { plain(spokenTypes(numbers)[it]) == type }
                }
                val number = index?.let { numbers.getOrNull(it) }
                when {
                    number != null -> ask(State.Confirm(s.c.copy(
                        displayName = "${s.c.displayName}, ${spokenTypes(numbers)[index]}",
                        phoneNumber = number.number,
                        numbers = emptyList(),
                    )))
                    said == Command.No -> end("Ακυρώθηκε.")
                    else -> repeat(s)
                }
            }
            is State.Station -> when (said) {
                is Command.Unknown -> {
                    state = State.Idle
                    listOf(Effect.PlayStation(said.text))
                }
                Command.No -> end("Ακυρώθηκε.")
                else -> repeat(s)
            }
            is State.Remote -> when (said) {
                Command.Repeat -> readRemote()
                Command.Connect -> accept()
                Command.No -> end("Ακυρώθηκε.")
                // The user may be talking with the helper meanwhile: keep waiting.
                null, is Command.Unknown ->
                    if (++s.waits < REMOTE_WAITS) listOf<Effect>(Effect.Listen()) else end(REMOTE_LATER)
                else -> repeat(s)
            }
            is State.Incoming -> when (said) {
                Command.Yes -> end("Απαντώ.") + Effect.Answer
                Command.No -> end("Απορρίπτω την κλήση.") + Effect.Reject
                else -> repeat(s)
            }
            is State.HelpCountdown -> dial(s.helpers.first(), s.helpers.drop(1), help = true)
        }
    }

    // One more try. A second failure cancels: the helper is not called on a stop that could not be heard.
    private fun helpListenFailed(s: State.HelpCountdown): List<Effect> {
        if (s.failures++ == 0) {
            return listOf(Effect.Say("Δεν σε άκουσα. Πες σταμάτα για ακύρωση."), Effect.Listen(HELP_WAIT_MS))
        }
        return end("Δεν μπόρεσα να σε ακούσω. Η κλήση ακυρώθηκε.") + askRinging()
    }

    private fun startHelp(): List<Effect> {
        helpRest = emptyList() // an older offer must not cut into this countdown
        val all = helpers()
        val first = all.firstOrNull() ?: return end("Δεν έχει οριστεί επαφή βοήθειας.") + askRinging()
        state = State.HelpCountdown(all)
        return listOf(
            Effect.Say("Κατάλαβα πως θες να καλέσω βοήθεια. Θα καλέσω: ${first.displayName}.\n" +
                    "Αν έγινε κατά λάθος, πες σταμάτα μετά το «Ακούω».\n" +
                    "Έχεις τέσσερα δευτερόλεπτα, αλλιώς θα πραγματοποιήσω την κλήση."),
            Effect.Listen(HELP_WAIT_MS),
        )
    }

    private fun startEmergency(s: Service): List<Effect> {
        helpRest = emptyList()
        // Unreadable contacts must not stop an emergency call.
        val saved = runCatching { book.named(s.contactName) }.getOrNull()
        return ask(State.Confirm(saved ?: contact(s.contactName, s.number)))
    }

    private fun askRinging(): List<Effect> = ringing?.let { ask(State.Incoming(it)) }.orEmpty()

    private fun dial(c: Contact, rest: List<Contact>, help: Boolean): List<Effect> {
        helpRest = rest
        dialled = c
        val call = Effect.Dial(c.phoneNumber)
        helpAction = call.takeIf { help }
        return end("Καλώ: ${c.displayName}.") + call
    }

    private fun command(said: Command): List<Effect> = when (said) {
        is Command.Call -> reading("τις επαφές") {
            when (val m = book.find(said.name)) {
                is Match.One -> confirmCall(m.c)
                // shortcut: AVA returns only the best three namesakes, add paging if the user has more
                is Match.Several -> ask(State.Choose(m.all.take(3)))
                Match.None -> end("Δεν βρήκα αυτή την επαφή.")
            }
        }
        Command.Time -> now().let { end("Σήμερα είναι ${spokenDay(it)}. Η ώρα είναι ${spokenClock(it)}.") }
        // Listens again at once, so a command can follow without waking APA.
        Command.Menu -> {
            state = State.Command()
            listOf(Effect.Say(MENU), Effect.Listen())
        }
        Command.OpenAssistant -> end("Ανοίγω τον βοηθό.") + Effect.OpenAssistant
        Command.Tv -> {
            stationMisses = 0
            val q = State.Station()
            listOf(Effect.Say("Ανοίγω την τηλεόραση."), Effect.OpenTv) + ask(q)
        }
        Command.Pause -> end("Παύση.") + Effect.PauseMedia
        Command.Resume -> end("Συνεχίζω.") + Effect.ResumeMedia
        Command.RemoteHelp -> {
            remoteOpen = true
            listOf<Effect>(Effect.Say("Ανοίγω την απομακρυσμένη βοήθεια.")) + readRemote()
        }
        Command.Repeat, Command.Connect -> when {
            !remoteOpen -> end("Αυτό δεν μπορώ να το κάνω ακόμη.")
            said == Command.Repeat -> readRemote()
            else -> accept()
        }
        Command.Notifications -> reading("τις ειδοποιήσεις") { readNotices() }
        Command.MissedCalls -> reading("το ιστορικό κλήσεων") { readMissed() }
        else -> end("Αυτό δεν μπορώ να το κάνω ακόμη.")
    }

    // Only for a call the user asked for by name: help and emergency calls never ask which number.
    private fun confirmCall(c: Contact): List<Effect> =
        ask(if (c.numbers.size > 1) State.ChooseNumber(c) else State.Confirm(c))

    // A list that could not be read must never sound like an empty one.
    private fun reading(what: String, block: () -> List<Effect>): List<Effect> = try {
        block()
    } catch (e: SecurityException) {
        end("Δεν έχω άδεια για $what.")
    } catch (e: RuntimeException) { // a provider can fail in other ways; the service must not crash
        end("Δεν μπόρεσα να διαβάσω $what.")
    }

    // Reads only the calls not read before; the newest one read is remembered.
    private fun readMissed(): List<Effect> {
        val all = missed()
        if (all.isEmpty()) return end("Δεν έχεις αναπάντητες κλήσεις.")
        val seen = seenUntil()
        val calls = all.filter { it.date > seen }
        if (calls.isEmpty()) return end("Δεν έχεις νέες αναπάντητες κλήσεις.")
        markSeen(all.maxOf { it.date })
        state = State.Idle
        // sms: they are already marked as read, so one that is cut off must be said later.
        // Once per caller, so one who rang often cannot hide the others.
        return calls.groupBy { it.who.number }.values.map { own ->
            val times = if (own.size > 1) ", ${own.size} φορές" else ""
            Effect.Say("Αναπάντητη κλήση από: ${spokenCaller(own[0].who)}, ${own[0].time}$times.", sms = true)
        }
    }

    private fun readNotices(): List<Effect> {
        val all = notices()
        if (all.isEmpty()) return end("Δεν έχεις ειδοποιήσεις.")
        state = State.Idle
        return all.map { Effect.Say("Ειδοποίηση από ${it.app}: ${spokenSms(it.text)}") }
    }

    private fun accept(): List<Effect> = end("Περιμένω το αίτημα σύνδεσης.") + Effect.AcceptRemote

    private fun readRemote(): List<Effect> = listOf<Effect>(Effect.ReadRemoteId) + ask(State.Remote(), REMOTE_ASK)

    private fun ask(q: State.Pending, text: String = q.question): List<Effect> {
        state = q
        return listOf(Effect.Say(text), Effect.Listen())
    }

    private fun repeat(q: State.Pending, text: String = q.question): List<Effect> {
        if (q.repeated) return end("Ακυρώθηκε.")
        q.repeated = true
        return ask(q, text)
    }

    private fun end(text: String): List<Effect> {
        state = State.Idle
        return listOf(Effect.Say(text))
    }
}
