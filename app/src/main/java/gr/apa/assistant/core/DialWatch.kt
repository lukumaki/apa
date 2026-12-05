package gr.apa.assistant.core

private const val CALL_START_MS = 10_000L
// shortcut: a failing dial also puts the audio in call for a moment (0.65 s in airplane mode on the emulator);
// raise this if the tablet takes longer to give up without signal.
private const val CALL_HOLD_MS = 3_000L

// Android accepts a dial even when no call will follow (airplane mode), so each one is watched.
// Times are in milliseconds.
class DialWatch {
    // Report: say that the call failed, then end it. EndOnly: the failure was already said.
    enum class Due { Report, EndOnly }

    private var deadline = 0L
    private var due: Due? = null // null: nothing watched
    private var inCallSince: Long? = null

    // A dialled call is awaited.
    val starting get() = due == Due.Report
    val watching get() = due != null

    fun dialled(now: Long) {
        deadline = now + CALL_START_MS
        inCallSince = null
        due = Due.Report
    }

    // A dial failed while another event was being handled: the call is ended after that.
    fun failed(now: Long) {
        deadline = now
        inCallSince = null
        due = Due.EndOnly
    }

    fun drop() {
        due = null
    }

    // A call ended. true: it was the awaited dial giving up, which check() will now report,
    // so the end must not be passed on as well.
    fun ended(now: Long, wasActive: Boolean): Boolean {
        if (due == Due.EndOnly) drop() // this end serves
        if (due != Due.Report || !wasActive) return false
        // shortcut: a call that held but was not seen by check() for 3 s is judged here.
        if (inCallSince?.let { now - it >= CALL_HOLD_MS } == true) {
            drop()
            return false
        }
        deadline = now
        inCallSince = null
        return true
    }

    // Returns something once at most. free: nothing is ringing, spoken, asked or waiting to run.
    // Nothing is returned while in a call, and a call that holds drops the watch for good.
    fun check(now: Long, inCall: Boolean, free: Boolean): Due? {
        if (inCall) {
            val since = inCallSince ?: now.also { inCallSince = it }
            if (now - since >= CALL_HOLD_MS) drop()
            return null
        }
        inCallSince = null
        if (now < deadline || !free) return null
        return due.also { drop() }
    }
}
