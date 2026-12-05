package gr.apa.assistant.core

import gr.apa.assistant.core.CallTracker.Signal.Active
import gr.apa.assistant.core.CallTracker.Signal.Ended
import gr.apa.assistant.core.CallTracker.Signal.Incoming
import gr.apa.assistant.core.CallTracker.Signal.RingStarted
import org.junit.Assert.assertEquals
import org.junit.Test

class CallTrackerTest {
    private val t = CallTracker()
    private val none = emptyList<CallTracker.Signal>()

    @Test fun phaseFromRealState() {
        assertEquals(Phase.Idle, phase(ringing = false, offHook = false, audioInCall = false))
        assertEquals(Phase.Ringing, phase(ringing = true, offHook = false, audioInCall = false))
        assertEquals(Phase.Active, phase(ringing = false, offHook = true, audioInCall = false))
        assertEquals(Phase.Active, phase(ringing = false, offHook = false, audioInCall = true))
        assertEquals(Phase.Active, phase(ringing = true, offHook = false, audioInCall = true)) // call waiting
    }

    @Test fun numberedRingIsAnnouncedOnce() {
        t.number("690", 0)
        assertEquals(listOf(RingStarted, Incoming("690")), t.update(0, Phase.Ringing))
        t.number("690", 100)
        assertEquals(none, t.update(100, Phase.Ringing))
        assertEquals(none, t.update(9000, Phase.Ringing))
        assertEquals(listOf(Ended(false)), t.update(9500, Phase.Idle))
        assertEquals(none, t.update(10_000, Phase.Idle))
    }

    @Test fun lateNumberIsUsed() {
        assertEquals(listOf(RingStarted), t.update(0, Phase.Ringing))
        t.number("690", 200)
        assertEquals(listOf(Incoming("690")), t.update(200, Phase.Ringing))
    }

    @Test fun hiddenNumberIsAnnouncedOnce() {
        t.update(0, Phase.Ringing)
        assertEquals(none, t.update(1499, Phase.Ringing))
        assertEquals(listOf(Incoming("")), t.update(1500, Phase.Ringing))
        t.number("690", 1600)
        assertEquals(none, t.update(2000, Phase.Ringing))
    }

    @Test fun numberWithoutRingingAnnouncesNothing() {
        t.number("690", 0)
        assertEquals(none, t.update(0, Phase.Idle))
        assertEquals(none, t.update(6000, Phase.Idle))
        assertEquals(listOf(RingStarted), t.update(7000, Phase.Ringing)) // the faked number is gone
    }

    @Test fun answeredThenEnded() {
        t.number("690", 0); t.update(0, Phase.Ringing)
        assertEquals(listOf(Active), t.update(1000, Phase.Active))
        t.number("691", 2000) // a second call waiting: nothing
        assertEquals(none, t.update(2000, Phase.Active))
        assertEquals(listOf(Ended(true)), t.update(3000, Phase.Idle))
    }

    @Test fun waitingCallLeftRingingIsThenAnnounced() {
        t.update(0, Phase.Active)
        t.number("691", 1000); t.update(1000, Phase.Active)
        assertEquals(listOf(Ended(true), RingStarted, Incoming("691")), t.update(9000, Phase.Ringing))
    }
}
