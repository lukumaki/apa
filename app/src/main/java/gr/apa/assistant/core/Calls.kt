package gr.apa.assistant.core

enum class Phase { Idle, Ringing, Active }

// ringing and offHook are Android's call state. A second call waiting during a call also reads as
// ringing there, but the audio stays in call: that counts as Active.
fun phase(ringing: Boolean, offHook: Boolean, audioInCall: Boolean): Phase = when {
    audioInCall -> Phase.Active
    ringing -> Phase.Ringing
    offHook -> Phase.Active
    else -> Phase.Idle
}

private const val NUMBER_WAIT_MS = 1500L
private const val NUMBER_FRESH_MS = 5000L

// Turns readings of the real call state into signals. Broadcasts only bring the number,
// so a faked one announces nothing. Times are in milliseconds.
class CallTracker {
    sealed interface Signal {
        data object RingStarted : Signal
        // Once per ring; number is empty when no broadcast brought one in time.
        data class Incoming(val number: String) : Signal
        data object Active : Signal
        data class Ended(val wasActive: Boolean) : Signal
    }

    private var phase = Phase.Idle
    private var number: String? = null
    private var numberAt = 0L
    private var ringingSince = 0L
    private var announced = false

    fun number(value: String, now: Long) {
        number = value
        numberAt = now
    }

    fun update(now: Long, real: Phase): List<Signal> {
        val before = phase
        phase = real
        val signals = mutableListOf<Signal>()
        if (before != real) {
            if (before == Phase.Active) signals += Signal.Ended(wasActive = true)
            if (before == Phase.Ringing && real == Phase.Idle) signals += Signal.Ended(wasActive = false)
            if (real == Phase.Ringing) {
                ringingSince = now
                announced = false
                signals += Signal.RingStarted
            }
            if (real == Phase.Active) {
                number = null // a waiting call brings its own
                signals += Signal.Active
            }
            if (real == Phase.Idle) number = null
        } else if (real == Phase.Idle && now - numberAt >= NUMBER_FRESH_MS) {
            number = null
        }
        if (real == Phase.Ringing && !announced && (number != null || now - ringingSince >= NUMBER_WAIT_MS)) {
            announced = true
            signals += Signal.Incoming(number.orEmpty())
        }
        return signals
    }
}
