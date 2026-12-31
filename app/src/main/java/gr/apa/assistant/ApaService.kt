package gr.apa.assistant

import android.Manifest
import android.accessibilityservice.AccessibilityButtonController
import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.telephony.TelephonyManager
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import gr.apa.assistant.core.spokenRemoteId
import gr.apa.assistant.core.CallTracker
import gr.apa.assistant.core.Caller
import gr.apa.assistant.core.ContactBook
import gr.apa.assistant.core.DialWatch
import gr.apa.assistant.core.Dialog
import gr.apa.assistant.core.Effect
import gr.apa.assistant.core.Event
import gr.apa.assistant.core.NOT_DONE
import gr.apa.assistant.core.Phase
import gr.apa.assistant.core.phase
import gr.apa.assistant.core.stationKey

private const val WATCH_MS = 500L
// The state is also read for this long after a broadcast, which can run ahead of it.
private const val SETTLE_MS = 5000L
private const val UI_TRIES = 20 // at WATCH_MS: another app gets ten seconds to show what is pressed
private const val FAVOURITES = "Αγαπημένα"
private const val STATION_ID = "$TV:id/channel_name_textview"
private const val TV_LIST = "$TV:id/channel_recycler"
private const val TV_PAUSE = "Παύση"
private const val TV_PLAY = "Αναπαραγωγή"
private const val TV_SHOW = "Εμφάν." // starts the label of the button that brings up the player controls
private const val OWN_ID = "$REMOTE:id/own_addr"
private const val NO_ID = "Δεν μπόρεσα να διαβάσω τον αριθμό σύνδεσης."
private const val SYSTEM_UI = "com.android.systemui"
private const val MAYBE_CONNECTED = "Δέχτηκα το αίτημα σύνδεσης. Ρώτα αν σε βλέπουν."
private const val ACCEPT_TRIES = 60 // at WATCH_MS: the helper has half a minute to send the request
private const val MAX_SCROLLS = 15
private const val BACK_AFTER = 5 // looks without the favourites tab
// shortcut: found by its label; add labels if Google's wording or another language shows up.
// Gemini shows the English one on a Greek device since Google's December 2026 update.
private val LIVE_BUTTONS = setOf("Άνοιγμα Gemini Live", "Open Gemini Live")
// The Gemini app is a shell: its screen belongs to the Google app. Nothing is pressed elsewhere.
private val LIVE_PACKAGES = setOf("com.google.android.apps.bard", "com.google.android.googlequicksearchbox")
private const val NO_LIVE = "Άνοιξα τον βοηθό, αλλά δεν μπόρεσα να ξεκινήσω τη συνομιλία."

class ApaService : AccessibilityService() {
    companion object {
        var instance: ApaService? = null
            private set
    }

    private val main = Handler(Looper.getMainLooper())
    private var voice: Voice? = null
    private val phone = Phone(this)
    private val dialog = Dialog(
        ContactBook(phone::contacts), phone::missed, phone::helpers, notices = Notices::read,
        seenUntil = phone::missedSeen, markSeen = phone::setMissedSeen,
    )
    private var listening = false // a question is being asked or its answer awaited
    private var pendingAction: Effect? = null // dial, answer or reject that has not run yet
    private val watch = DialWatch()
    private val calls = CallTracker()
    private var syncUntil = 0L
    private var chain = emptyList<Effect>() // what is being spoken or done now, and what follows
    private var screenOnAt = 0L
    private var phoneEventAt = Long.MIN_VALUE

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            Dlog.i(TAG, intent.action.orEmpty())
            main.removeCallbacks(afterScreenOn)
            if (intent.action == Intent.ACTION_SCREEN_ON) {
                screenOnAt = SystemClock.elapsedRealtime()
                main.postDelayed(afterScreenOn, 1000)
            } else {
                screenClosed()
            }
        }
    }

    private val button = object : AccessibilityButtonController.AccessibilityButtonCallback() {
        override fun onClicked(controller: AccessibilityButtonController) = wake()
    }

    // A call or SMS can light the screen too; its broadcast may come just before SCREEN_ON.
    private val afterScreenOn = Runnable {
        if (phoneEventAt >= screenOnAt - 1000) Dlog.i(TAG, "No wake: screen lit by a call or SMS") else wake()
    }

    private val sendWoke = Runnable { if (phase() != Phase.Active) handle(Event.Woke) }

    private val syncLater = Runnable { syncCalls() }

    // Runs apart from Voice: a wake or cancelled speech must not end the watch.
    private val checkCall = object : Runnable {
        override fun run() {
            syncCalls() // an outgoing call is followed even if no broadcast comes
            val mode = audioMode()
            val now = phase()
            val free = now == Phase.Idle && mode == AudioManager.MODE_NORMAL && pendingAction == null &&
                !listening && voice?.speaking != true && !main.hasCallbacks(sendWoke)
            val starting = watch.starting
            val due = watch.check(SystemClock.elapsedRealtime(), now == Phase.Active, free)
            if (starting && due == null && !watch.watching) Dlog.i(TAG, "Call started, audio mode $mode")
            if (due != null) {
                Dlog.i(TAG, "Ending a call that never started: $due")
                // Not through handle(): that drops an event without effects and treats it as a phone event.
                val ended = dialog.on(Event.CallEnded)
                run(if (due == DialWatch.Due.Report) listOf(Effect.Say(NOT_DONE)) + ended else ended)
            }
            if (watch.watching) main.postDelayed(this, WATCH_MS)
        }
    }

    private var uiJob: Runnable? = null // presses in another app, still waiting for its screen

    // Runs step until it succeeds. A ring or call ends it quietly: its own event takes over.
    private fun onScreen(step: () -> Boolean, failed: () -> Unit, tries: Int = UI_TRIES, done: () -> Unit) {
        var left = tries
        val job = object : Runnable {
            override fun run() {
                if (phase() != Phase.Idle) return
                if (step()) done()
                else if (--left > 0) { main.postDelayed(this, WATCH_MS); return }
                else failed()
            }
        }
        uiJob = job
        main.postDelayed(job, WATCH_MS)
    }

    private fun rootOf(packages: Set<String>): AccessibilityNodeInfo? {
        clearCache() // no events are subscribed, so cached nodes can be stale
        return rootInActiveWindow?.takeIf { it.packageName?.toString() in packages }
    }

    private fun click(found: AccessibilityNodeInfo?): Boolean {
        var node = found
        while (node != null && !node.isClickable) node = node.parent
        return node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    private fun stations(root: AccessibilityNodeInfo) =
        root.findAccessibilityNodeInfosByViewId(STATION_ID).filter { it.isVisibleToUser }

    // Leaving the TV player for home only shrinks it to a floating window that plays on: close it first.
    private fun leaveApp() {
        val tv = rootOf(setOf(TV))
        if (tv != null && tv.findAccessibilityNodeInfosByViewId(TV_LIST).isEmpty()) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            main.postDelayed({ if (phase() == Phase.Idle) performGlobalAction(GLOBAL_ACTION_HOME) }, 1000)
        } else {
            performGlobalAction(GLOBAL_ACTION_HOME)
        }
    }

    private fun tvPlayerShown(): Boolean =
        rootOf(setOf(TV))?.let { it.findAccessibilityNodeInfosByViewId(TV_LIST).isEmpty() } == true

    // The TV app ignores the media keys, so its own button is pressed. The other button means already done.
    private fun pressTvButton(wanted: String, already: String): Boolean {
        val root = rootOf(setOf(TV)) ?: return false
        fun labelled(match: (String) -> Boolean) =
            find(root) { n -> n.contentDescription?.toString()?.let(match) == true }
        labelled { it == wanted }?.let { return click(it) }
        if (labelled { it == already } != null) return true
        click(labelled { it.startsWith(TV_SHOW) })
        return false
    }

    private fun tvButton(wanted: String, already: String, done: () -> Unit) = onScreen(
        { pressTvButton(wanted, already) },
        failed = {
            Log.w(TAG, "Cannot press the TV button")
            voice?.say("Δεν μπόρεσα να πατήσω το κουμπί της τηλεόρασης.") {}
        },
    ) {
        Dlog.i(TAG, "TV button done: $wanted")
        done()
    }

    private var remoteNumber: String? = null // as last read, ready to be said
    private var backs = 0
    private var misses = 0
    private var emptyList = false // the favourites tab is open and shows no station

    // The app may come back on its player: step back to the list, at most twice.
    private fun showFavourites(): Boolean {
        val root = rootOf(setOf(TV)) ?: return false
        val tab = find(root) { it.text?.toString() == FAVOURITES && it.isVisibleToUser }
        if (tab != null) {
            misses = 0
            if (!tab.isChecked) {
                click(tab)
                return false // confirmed on the next look
            }
            emptyList = stations(root).isEmpty()
            return !emptyList // the stations load after the tab
        }
        // A starting app has no tab yet either: only a screen that stays without one is left.
        if (++misses >= BACK_AFTER && backs < 2) {
            misses = 0
            backs++
            performGlobalAction(GLOBAL_ACTION_BACK)
        }
        return false
    }

    // All favourites, top to bottom. The list may be left scrolled, so it goes back to the top first.
    private fun readStations(done: (List<String>) -> Unit) {
        val names = linkedSetOf<String>()
        var scrolls = 0
        var up = true
        val read = { done(names.toList()) }
        onScreen(
            step = step@{
                val root = rootOf(setOf(TV)) ?: return@step false
                val list = root.findAccessibilityNodeInfosByViewId(TV_LIST).firstOrNull() ?: return@step false
                if (!up) names += stations(root).mapNotNull { it.text?.toString()?.ifBlank { null } }
                val direction = if (up) AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD else AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                val end = !list.performAction(direction) || ++scrolls >= MAX_SCROLLS
                if (up && end) {
                    up = false
                    scrolls = 0
                    return@step false
                }
                !up && end
            },
            failed = read,
            tries = 2 * MAX_SCROLLS + UI_TRIES,
            done = read,
        )
    }

    private fun playStation(name: String) {
        var scrolls = 0
        var up = true // first back to the top of the list
        onScreen(
            step = step@{
                val root = rootOf(setOf(TV)) ?: return@step false
                val wanted = stationKey(name)
                if (click(stations(root).firstOrNull { stationKey(it.text?.toString().orEmpty()) == wanted })) return@step true
                // By id: the category chips scroll too.
                val list = root.findAccessibilityNodeInfosByViewId(TV_LIST).firstOrNull() ?: return@step false
                val direction = if (up) AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD else AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                if (!list.performAction(direction) || ++scrolls >= MAX_SCROLLS) { up = false; scrolls = 0 }
                false
            },
            failed = {
                val seen = rootOf(setOf(TV))?.let(::stations)?.map { it.text }
                Dlog.w(TAG, "Station not found, on screen: $seen")
                handle(Event.StationMissing(name))
            },
            done = { Dlog.i(TAG, "Station pressed") },
        )
    }

    // Presses whatever of the three dialogs is showing; true once screen sharing has been started.
    private var requestAccepted = false // AnyDesk's own accept button was pressed
    private var acceptSeen = "" // logged when it changes

    private fun pressAccept(): Boolean {
        val root = rootOf(setOf(REMOTE, SYSTEM_UI)) ?: return false
        fun byId(id: String) = root.findAccessibilityNodeInfosByViewId(id).firstOrNull()
        val ok = byId("android:id/button1")
        // Labels of buttons only: the dialogs hold the caller's number.
        val seen = "${root.packageName}, children ${root.childCount}, button ${ok?.text}"
        if (seen != acceptSeen) Dlog.i(TAG, "Accept sees: $seen".also { acceptSeen = seen })
        if (root.packageName?.toString() == SYSTEM_UI) {
            // Only AnyDesk's request: another app may ask to record too.
            return byId("android:id/alertTitle")?.text?.contains("AnyDesk") == true && click(ok)
        }
        val risk = byId("$REMOTE:id/local_scam_warning_dialog_agree_checkbox")
        // The warning's accept button stays disabled until its box is ticked. "Do not show again" is left alone.
        if (risk != null && !risk.isChecked) click(risk)
        else if (risk != null && ok?.isEnabled == true) click(ok)
        else if (byId("$REMOTE:id/dialog_accept_title_text") != null && click(ok)) requestAccepted = true
        return false
    }

    // Pressed only while the dialer shows exactly the number that was confirmed.
    // shortcut: the ids of Google's Phone app; add the tablet's dialer if it is another one.
    private fun pressDialerCall(digits: String) = onScreen(
        step = step@{
            val dialer = phone.dialer() ?: return@step false
            val root = rootOf(setOf(dialer)) ?: return@step false
            fun byId(id: String) = root.findAccessibilityNodeInfosByViewId("$dialer:id/$id").firstOrNull()
            if (byId("digits")?.text?.filter { it.isDigit() }?.toString() != digits) return@step false
            byId("dialpad_voice_call_button")?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        },
        // DialWatch then says that the call was not made.
        failed = { Log.w(TAG, "Cannot press the dialer's call button") },
    ) {
        Dlog.i(TAG, "Dialer call button pressed")
        watch.dialled(SystemClock.elapsedRealtime()) // the time to start counts from here
    }

    private fun pressLiveButton(): Boolean {
        val root = rootOf(LIVE_PACKAGES) ?: return false
        // Walked by hand: Gemini's screen does not answer findAccessibilityNodeInfosByText.
        return click(find(root) { it.contentDescription?.toString() in LIVE_BUTTONS && it.isVisibleToUser })
    }

    private fun find(node: AccessibilityNodeInfo, wanted: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? =
        if (wanted(node)) node
        else (0 until node.childCount).firstNotNullOfOrNull { i -> node.getChild(i)?.let { find(it, wanted) } }

    private fun watchCall() {
        main.removeCallbacks(checkCall)
        main.postDelayed(checkCall, WATCH_MS)
    }

    override fun onServiceConnected() {
        voice = Voice(this)
        val filter = IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) }
        registerReceiver(screen, filter, RECEIVER_NOT_EXPORTED)
        accessibilityButtonController.registerAccessibilityButtonCallback(button)
        instance = this
        Dlog.i(TAG, "Service connected")
        Recognizers.discover(this)
        HealthJob.hush()
        HealthJob.schedule(this)
        syncCalls() // a call may already be there
    }

    override fun onDestroy() {
        if (voice != null) {
            instance = null
            unregisterReceiver(screen)
            accessibilityButtonController.unregisterAccessibilityButtonCallback(button)
            main.removeCallbacksAndMessages(null)
            voice?.shutdown()
            voice = null
        }
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    private fun audioMode() = getSystemService(AudioManager::class.java).mode

    // The real call state. Without READ_PHONE_STATE only the audio mode is left.
    private fun phase(): Phase {
        val mode = audioMode()
        val state = phone.callState()
        return phase(
            ringing = if (state == null) mode == AudioManager.MODE_RINGTONE else state == TelephonyManager.CALL_STATE_RINGING,
            offHook = state == TelephonyManager.CALL_STATE_OFFHOOK,
            audioInCall = mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION,
        )
    }

    // Main thread only. number: of a ringing call, if the broadcast had it.
    fun phoneBroadcast(number: String?) {
        val now = SystemClock.elapsedRealtime()
        if (number != null) calls.number(number, now)
        syncUntil = now + SETTLE_MS
        syncCalls()
    }

    private fun syncCalls() {
        main.removeCallbacks(syncLater)
        val now = SystemClock.elapsedRealtime()
        val real = phase()
        // Scheduled first: handling a signal can call back in here.
        if (real != Phase.Idle || now < syncUntil) main.postDelayed(syncLater, WATCH_MS)
        calls.update(now, real).forEach(::onCall)
    }

    private fun onCall(signal: CallTracker.Signal) {
        // The type only: Incoming holds the number.
        Dlog.i(TAG, "Call signal ${signal::class.simpleName}")
        when (signal) {
            CallTracker.Signal.RingStarted -> {
                phoneEventAt = SystemClock.elapsedRealtime()
                // A new ring: nothing confirmed earlier may run on it, except help, which answers it.
                if (!dialog.helpPending) dropPendingAction()
            }
            is CallTracker.Signal.Incoming ->
                handle(Event.IncomingCall(Caller(phone.nameFor(signal.number), signal.number)))
            CallTracker.Signal.Active -> {
                dropPendingAction()
                handle(Event.CallActive)
            }
            is CallTracker.Signal.Ended ->
                if (watch.ended(SystemClock.elapsedRealtime(), signal.wasActive)) watchCall()
                else handle(Event.CallEnded)
        }
    }

    private fun dropPendingAction() {
        val action = pendingAction ?: return
        pendingAction = null
        if (action is Effect.Dial) dialog.dialDropped()
        cancelVoice()
    }

    private fun wake() {
        if (pendingAction != null) {
            Dlog.i(TAG, "No wake: phone action pending")
            return
        }
        // Waking now would forget the next helper. Ringing still gets through.
        if (watch.starting && phase() == Phase.Idle) {
            Dlog.i(TAG, "No wake: call starting")
            return
        }
        if (dialog.helpCountdown) {
            Dlog.i(TAG, "No wake: help countdown")
            return
        }
        if (phase() == Phase.Active) {
            Dlog.i(TAG, "No wake: in a call")
            return
        }
        Dlog.i(TAG, "Wake")
        cancelVoice()
        if (phase() == Phase.Idle) phone.pauseMedia() // so APA can hear over TV or video
        main.removeCallbacks(sendWoke)
        main.post(sendWoke)
    }

    // Never interrupts: the screen may go off in the middle of a question or the help countdown.
    private fun screenClosed() {
        if (phase() == Phase.Active || listening || voice?.speaking == true || main.hasCallbacks(sendWoke)) return
        run(listOf(Effect.Say("Η οθόνη έκλεισε.")))
    }

    // Main thread only.
    fun handle(e: Event) {
        if (e is Event.IncomingCall || e is Event.Sms || e == Event.CallEnded) {
            phoneEventAt = SystemClock.elapsedRealtime()
        }
        if (e is Event.Heard || e == Event.HeardNothing || e == Event.ListenFailed) listening = false
        val effects = dialog.on(e)
        // Never in the middle of other speech: it waits for the end of what is going on.
        if (e is Event.Sms) return if (busy()) dialog.hold(effects) else run(effects)
        // Nothing may be said or heard into a call that has just become active.
        if (e == Event.CallActive) cancelVoice()
        if (effects.isEmpty()) return
        cancelVoice()
        // Cancelled speech must not take the phone action queued behind it along.
        val owed = pendingAction ?: return run(effects)
        val failure = perform(owed) ?: return run(effects)
        // The call is ended only after this event: at once, it would close an incoming call's question.
        if (owed is Effect.Dial) {
            watch.failed(SystemClock.elapsedRealtime())
            watchCall()
        }
        run(listOf(Effect.Say(failure)) + effects)
    }

    private fun busy() =
        voice?.speaking != false || listening || pendingAction != null || main.hasCallbacks(sendWoke) ||
            uiJob?.let(main::hasCallbacks) == true

    // Main thread only. Never over a question, a countdown or a call: it waits like an SMS.
    fun warn(text: String) {
        dialog.warn(text)
        if (!busy() && phase() == Phase.Idle) dialog.release().takeIf { it.isNotEmpty() }?.let(::run)
    }

    private fun cancelVoice() {
        voice?.stop()
        uiJob?.let(main::removeCallbacks)
        listening = false
        // Cancelled speech must not take an unread SMS with it.
        dialog.hold(chain.filter { it is Effect.Say && it.sms })
        chain = emptyList()
    }

    private fun run(effects: List<Effect>) {
        effects.firstOrNull { it is Effect.Dial || it == Effect.Answer || it == Effect.Reject }
            ?.let { pendingAction = it }
        if (effects.any { it is Effect.Listen }) listening = true
        step(effects)
    }

    // Each effect starts when the one before has finished speaking.
    private fun step(effects: List<Effect>) {
        val voice = voice ?: return
        chain = effects
        val first = effects.firstOrNull() ?: run {
            // Held SMS come out now, unless a wake is about to be sent.
            if (!listening && !main.hasCallbacks(sendWoke)) dialog.release().takeIf { it.isNotEmpty() }?.let(::run)
            return
        }
        val next = { step(effects.drop(1)) }
        when (first) {
            is Effect.Say -> voice.say(first.text, next)
            is Effect.Listen -> voice.listen(first.timeoutMs) { handle(it) }
            // The chain stops here: no release(), so nothing is spoken over the assistant.
            Effect.OpenAssistant -> {
                chain = emptyList()
                if (!phone.openAssistant()) return voice.say("Δεν μπόρεσα να ανοίξω τον βοηθό.") {}
                onScreen(
                    step = ::pressLiveButton,
                    failed = {
                        Log.w(TAG, "Gemini Live button not found")
                        voice.say(NO_LIVE) {}
                    },
                    done = { Dlog.i(TAG, "Gemini Live pressed") },
                )
            }
            Effect.StopMedia -> {
                // After the speech: a player paused on wake starts again when APA falls silent. Never over a call.
                if (phase() == Phase.Idle) {
                    phone.stopMedia()
                    leaveApp()
                }
                next()
            }
            Effect.PauseMedia -> {
                phone.pauseMedia()
                if (tvPlayerShown()) tvButton(TV_PAUSE, TV_PLAY) { next() } else next()
            }
            Effect.ResumeMedia -> if (tvPlayerShown()) {
                tvButton(TV_PLAY, TV_PAUSE) { next() }
            } else {
                phone.playMedia()
                next()
            }
            Effect.ReadRemoteId -> {
                // A connection request may cover the number: the one read before is still right.
                val failed = {
                    Log.w(TAG, "Cannot read the remote help number")
                    remoteNumber?.let { voice.say(it, next) } ?: run {
                        chain = emptyList()
                        listening = false
                        dialog.on(Event.RemoteFailed)
                        voice.say(NO_ID) {}
                    }
                }
                if (!phone.openRemote()) return failed()
                onScreen(
                    step = {
                        val shown = rootOf(setOf(REMOTE))?.findAccessibilityNodeInfosByViewId(OWN_ID)?.firstOrNull()?.text
                        shown?.let { spokenRemoteId(it.toString()) }?.also { remoteNumber = it } != null
                    },
                    failed = failed,
                ) { remoteNumber?.let { voice.say(it, next) } }
            }
            Effect.AcceptRemote -> {
                chain = emptyList()
                requestAccepted = false
                acceptSeen = ""
                val failed = {
                    // Android may not ask about sharing again: then the connection is up without that last press.
                    if (requestAccepted && rootOf(setOf(SYSTEM_UI)) == null) {
                        Log.w(TAG, "Request accepted, no sharing prompt")
                        voice?.say(MAYBE_CONNECTED) {}
                        Unit
                    } else {
                        Log.w(TAG, "No connection request accepted")
                        handle(Event.NoRequest)
                    }
                }
                if (rootOf(setOf(SYSTEM_UI)) == null && !phone.openRemote()) return failed()
                onScreen(::pressAccept, failed, ACCEPT_TRIES) {
                    Dlog.i(TAG, "Remote connection accepted")
                    voice.say("Η σύνδεση έγινε.") {}
                }
            }
            Effect.OpenTv -> {
                val failed = {
                    Log.w(TAG, "Cannot show the TV favourites")
                    chain = emptyList()
                    listening = false
                    dialog.on(Event.TvFailed)
                    voice.say(if (emptyList) "Δεν υπάρχουν αγαπημένοι σταθμοί." else "Δεν μπόρεσα να ανοίξω την τηλεόραση.") {}
                }
                emptyList = false
                if (!phone.openTv()) return failed()
                backs = 0
                misses = 0
                onScreen(::showFavourites, failed) {
                    readStations { names ->
                        if (names.isEmpty()) next()
                        else voice.say(names.joinToString(", ", "Οι σταθμοί είναι: ", "."), next)
                    }
                }
            }
            is Effect.PlayStation -> {
                chain = emptyList()
                playStation(first.name)
            }
            is Effect.Dial, Effect.Answer, Effect.Reject -> {
                if (first is Effect.Dial) syncCalls() // a call that has just started may cancel it
                if (pendingAction != first) return // cancelled
                if (first is Effect.Dial) {
                    dialog.insteadOfDial(phase() == Phase.Ringing)?.let {
                        pendingAction = null
                        return run(it + effects.drop(1))
                    }
                }
                val failure = perform(first) ?: return next()
                // A failed dial is an ended call: held SMS come out and the next helper is offered.
                // A failed answer or reject is not, the phone may still ring.
                val ended = if (first is Effect.Dial) dialog.on(Event.CallEnded) else emptyList()
                run(listOf(Effect.Say(failure)) + effects.drop(1) + ended)
            }
        }
    }

    // Returns what to say if the action failed, null if it went through.
    private fun perform(action: Effect): String? {
        pendingAction = null
        dialog.actionRun()
        val emergency = (action as? Effect.Dial)?.let { dialDigits(it.number) }?.takeIf(phone::isEmergency)
        // Before the dialer opens: one that opens on a sleeping screen places an empty number.
        if (emergency != null) phone.wakeScreen()
        val done = when (action) {
            is Effect.Dial -> phase() != Phase.Ringing && phone.dial(action.number) // never over a ring
            // Checked against the real state: on an active call, reject would hang it up.
            Effect.Answer -> phase() == Phase.Ringing && phone.answer()
            Effect.Reject -> phase() == Phase.Ringing && phone.reject()
            is Effect.Say, is Effect.Listen, Effect.OpenAssistant, Effect.OpenTv, Effect.ReadRemoteId, Effect.AcceptRemote, Effect.StopMedia, Effect.PauseMedia, Effect.ResumeMedia, is Effect.PlayStation -> error("Not a phone action")
        }
        if (action is Effect.Dial) {
            watch.drop() // an older call no longer matters
            if (done) {
                watch.dialled(SystemClock.elapsedRealtime())
                watchCall()
                emergency?.let(::pressDialerCall)
            }
        } else if (action == Effect.Answer && done) {
            watch.drop() // the user is in the answered call
        }
        // The type only: a Dial holds the number.
        Dlog.i(TAG, "Phone action ${action::class.simpleName}: ${if (done) "done" else "failed"}")
        if (done) return null
        val (permission, what) = if (action is Effect.Dial) {
            Manifest.permission.CALL_PHONE to "τις τηλεφωνικές κλήσεις"
        } else {
            Manifest.permission.ANSWER_PHONE_CALLS to "την απάντηση κλήσεων"
        }
        return if (phone.has(permission)) NOT_DONE else "$NOT_DONE Δεν έχω άδεια για $what."
    }
}
