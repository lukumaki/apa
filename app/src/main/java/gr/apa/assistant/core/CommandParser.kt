package gr.apa.assistant.core

import java.text.Normalizer

// Saved as contacts under these names; the number is used if the contact is missing.
enum class Service(val contactName: String, val number: String) {
    Police("Αστυνομία", "100"), Fire("Πυροσβεστική", "199"), Ambulance("Ασθενοφόρο", "166")
}

sealed interface Command {
    data class Emergency(val service: Service) : Command
    data class Call(val name: String) : Command
    data object Help : Command
    data object Stop : Command
    data object Pause : Command
    data object Resume : Command
    data object Yes : Command
    data object No : Command
    data object MissedCalls : Command
    data object Notifications : Command
    data object Time : Command
    data object Menu : Command // reads out the main commands
    data object OpenAssistant : Command
    data object Tv : Command
    data object RemoteHelp : Command
    data object Repeat : Command // the remote help number
    data object Connect : Command // accept the remote help connection
    data class Choice(val index: Int) : Command // 0-based
    data class Unknown(val text: String) : Command
}

// Lower case, no accents, no punctuation. Digits stay.
internal fun plain(text: String): String =
    Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}"), "")
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()

private fun words(vararg w: String) = w.map(::plain).toSet()

// Whole utterance must equal an entry: free speech is never guessed into a command.
private val fixed: Map<String, Command> = buildMap {
    fun add(c: Command, vararg w: String) = words(*w).forEach { put(it, c) }
    add(Command.Yes, "ναι", "εντάξει")
    add(Command.No, "όχι", "άκυρο")
    add(Command.Stop, "σταμάτα")
    add(Command.Help, "βοήθεια")
    add(Command.Emergency(Service.Police), "αστυνομία")
    add(Command.Emergency(Service.Fire), "φωτιά", "πυροσβεστική")
    add(Command.Emergency(Service.Ambulance), "ασθενοφόρο")
    add(Command.Repeat, "επανάληψη")
    add(Command.Connect, "σύνδεση")
    add(Command.Pause, "παύση")
    add(Command.Resume, "συνέχισε")
    add(Command.Choice(0), "ένα", "1")
    add(Command.Choice(1), "δύο", "2")
    add(Command.Choice(2), "τρία", "3")
}
// Everything that opens something starts with "άνοιξε". The article is what the recognizer may add.
private val phrases: Map<String, Command> =
    words("θέλω βοήθεια", "χρειάζομαι βοήθεια").associateWith { Command.Help } +
        words("άνοιξε αναπάντητες", "άνοιξε τις αναπάντητες").associateWith { Command.MissedCalls } +
        words("άνοιξε ειδοποιήσεις", "άνοιξε τις ειδοποιήσεις").associateWith { Command.Notifications } +
        words("τι ώρα είναι", "τι ημέρα είναι", "τι μέρα είναι", "τι ημέρα είναι σήμερα", "τι μέρα είναι σήμερα").associateWith { Command.Time } +
        words("κεντρικό μενού").associateWith { Command.Menu } +
        words("άνοιξε βοηθό", "άνοιξε τον βοηθό", "άνοιξε το βοηθό", "άνοιξε βοηθώ").associateWith { Command.OpenAssistant } +
        words("άνοιξε τηλεόραση", "άνοιξε την τηλεόραση", "άνοιξε τη τηλεόραση").associateWith { Command.Tv } +
        words("άνοιξε απομακρυσμένη βοήθεια", "άνοιξε την απομακρυσμένη βοήθεια").associateWith { Command.RemoteHelp }

// Opening commands only: one letter off is accepted for words of 5+ letters. Calls and help stay exact.
private val opens = phrases.filterKeys { it.startsWith("ανοιξε ") }

private fun openNear(tokens: List<String>): Command? = opens.entries.firstOrNull { (key, _) ->
    val want = key.split(" ")
    want.size == tokens.size && want.zip(tokens).all { (w, t) -> w == t || (w.length >= 5 && edits(w, t) <= 1) }
}?.value

// Levenshtein distance: letters added, missing or changed.
private fun edits(a: String, b: String): Int {
    var prev = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        val cur = IntArray(b.length + 1)
        cur[0] = i
        for (j in 1..b.length) {
            cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        }
        prev = cur
    }
    return prev[b.length]
}

// Station names as shown and as heard differ in accents and spaces.
fun stationKey(name: String): String = plain(name).replace(" ", "")

private val callVerbs = words("κάλεσε", "τηλεφώνησε")
private val stopWord = plain("σταμάτα")
private val phoneWord = plain("τηλέφωνο")
private val articles = words("τον", "την", "τη", "το", "στον", "στην", "στη", "στο")

fun parse(text: String): Command {
    val said = plain(text)
    val tokens = said.split(" ")
    // A word said twice ("ναι ναι") counts as said once.
    fixed[tokens.distinct().singleOrNull()]?.let { return it }
    phrases[said]?.let { return it }
    openNear(tokens)?.let { return it }
    if (tokens.first() == stopWord) return Command.Stop // whatever follows
    // Only cancel words, even different ones. Mixed no and stop words mean Stop, which never rejects a call.
    val meant = tokens.map { fixed[it] }.toSet()
    if (meant.all { it == Command.No || it == Command.Stop }) return meant.singleOrNull() ?: Command.Stop
    if (tokens.first() !in callVerbs) return Command.Unknown(text)
    var name = tokens.drop(1)
    if (name.firstOrNull() == phoneWord) name = name.drop(1)
    if (name.firstOrNull() in articles) name = name.drop(1)
    if (name.isEmpty()) return Command.Unknown(text)
    val who = name.joinToString(" ")
    return fixed[who]?.takeIf { it is Command.Emergency || it == Command.Help } ?: Command.Call(who)
}
