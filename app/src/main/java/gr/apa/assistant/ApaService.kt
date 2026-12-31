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

private const val WATCH_MS = 500L
// The state is also read for this long after a broadcast, which can run ahead of it.
private const val SETTLE_MS = 5000L
private const val NO_ID = "Δεν μπόρεσα να διαβάσω τον αριθμό σύνδεσης."
private const val MAYBE_CONNECTED = "Δέχτηκα το αίτημα σύνδεσης. Ρώτα αν σε βλέπουν."
private const val NO_LIVE = "Άνοιξα τον βοηθό, αλλά δεν μπόρεσα να ξεκινήσω τη συνομιλία."

class ApaService : AccessibilityService() {
    companion object {
        var instance: ApaService? = null
            private set
    }

    private val main = Handler(Looper.getMainLooper())
    private var voice: Voice? = null
    private val apps = OtherApps(this, main) { phase() == Phase.Idle }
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

    private fun tvButtonFailed() {
        voice?.say("Δεν μπόρεσα να πατήσω το κουμπί της τηλεόρασης.") {}
    }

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
            apps.pending

    // Main thread only. Never over a question, a countdown or a call: it waits like an SMS.
    fun warn(text: String) {
        dialog.warn(text)
        if (!busy() && phase() == Phase.Idle) dialog.release().takeIf { it.isNotEmpty() }?.let(::run)
    }

    private fun cancelVoice() {
        voice?.stop()
        apps.cancel()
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
                apps.startLive { voice.say(NO_LIVE) {} }
            }
            Effect.StopMedia -> {
                // After the speech: a player paused on wake starts again when APA falls silent. Never over a call.
                if (phase() == Phase.Idle) {
                    phone.stopMedia()
                    apps.leaveApp()
                }
                next()
            }
            Effect.PauseMedia -> {
                phone.pauseMedia()
                if (apps.tvPlayerShown()) apps.tvButton(TV_PAUSE, TV_PLAY, ::tvButtonFailed) { next() } else next()
            }
            Effect.ResumeMedia -> if (apps.tvPlayerShown()) {
                apps.tvButton(TV_PLAY, TV_PAUSE, ::tvButtonFailed) { next() }
            } else {
                phone.playMedia()
                next()
            }
            Effect.ReadRemoteId -> {
                // A connection request may cover the number: the one read before is still right.
                val failed = {
                    Log.w(TAG, "Cannot read the remote help number")
                    apps.remoteNumber?.let { voice.say(it, next) } ?: run {
                        chain = emptyList()
                        listening = false
                        dialog.on(Event.RemoteFailed)
                        voice.say(NO_ID) {}
                    }
                }
                if (!phone.openRemote()) return failed()
                apps.readRemoteNumber(failed) { voice.say(it, next) }
            }
            Effect.AcceptRemote -> {
                chain = emptyList()
                apps.forgetRequest()
                val failed = {
                    // Android may not ask about sharing again: then the connection is up without that last press.
                    if (apps.requestAccepted && !apps.sharingPrompt()) {
                        Log.w(TAG, "Request accepted, no sharing prompt")
                        voice?.say(MAYBE_CONNECTED) {}
                        Unit
                    } else {
                        Log.w(TAG, "No connection request accepted")
                        handle(Event.NoRequest)
                    }
                }
                if (!apps.sharingPrompt() && !phone.openRemote()) return failed()
                apps.acceptRemote(failed) {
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
                    voice.say(if (apps.noStations) "Δεν υπάρχουν αγαπημένοι σταθμοί." else "Δεν μπόρεσα να ανοίξω την τηλεόραση.") {}
                }
                apps.forgetStations()
                if (!phone.openTv()) return failed()
                apps.showStations(failed) { names ->
                    if (names.isEmpty()) next()
                    else voice.say(names.joinToString(", ", "Οι σταθμοί είναι: ", "."), next)
                }
            }
            is Effect.PlayStation -> {
                chain = emptyList()
                apps.playStation(first.name) { handle(Event.StationMissing(first.name)) }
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
                // The time to start counts again from the press.
                emergency?.let { apps.pressDialerCall(phone::dialer, it) { watch.dialled(SystemClock.elapsedRealtime()) } }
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
