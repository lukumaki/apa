package gr.apa.assistant.core

import gr.apa.assistant.core.DialWatch.Due
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DialWatchTest {
    private val w = DialWatch().apply { dialled(1000) }

    @Test fun callThatNeverStartsIsReportedOnce() {
        assertNull(w.check(10_999, inCall = false, free = true))
        assertEquals(Due.Report, w.check(11_000, inCall = false, free = true))
        assertNull(w.check(12_000, inCall = false, free = true))
    }

    @Test fun heldCallIsNeverReported() {
        assertNull(w.check(4000, inCall = true, free = false))
        assertNull(w.check(6999, inCall = true, free = false))
        assertTrue(w.watching)
        assertNull(w.check(7000, inCall = true, free = false))
        assertFalse(w.watching)
        assertNull(w.check(60_000, inCall = false, free = true)) // it ended later
    }

    @Test fun activeAtTheDeadlineIsNotReported() {
        assertNull(w.check(11_000, inCall = true, free = true))
        assertNull(w.check(14_000, inCall = true, free = true))
        assertFalse(w.watching)
    }

    // Airplane mode: the audio is in call for well under a second.
    @Test fun briefInCallIsStillReported() {
        assertNull(w.check(1500, inCall = true, free = false))
        assertNull(w.check(2000, inCall = false, free = true))
        assertEquals(Due.Report, w.check(11_000, inCall = false, free = true))
    }

    @Test fun separateShortSpellsDoNotAddUp() {
        w.check(2000, inCall = true, free = false)
        w.check(3000, inCall = false, free = true)
        w.check(6000, inCall = true, free = false)
        assertEquals(Due.Report, w.check(11_000, inCall = false, free = true))
    }

    @Test fun waitsUntilFree() {
        assertNull(w.check(11_000, inCall = false, free = false))
        assertEquals(Due.Report, w.check(30_000, inCall = false, free = true))
    }

    @Test fun droppedWatchSaysNothing() {
        w.drop()
        assertNull(w.check(11_000, inCall = false, free = true))
    }

    @Test fun newDialRestartsTheTime() {
        w.dialled(8000)
        assertNull(w.check(11_000, inCall = false, free = true))
        assertEquals(Due.Report, w.check(18_000, inCall = false, free = true))
    }

    @Test fun failedDialIsEndedAsSoonAsFree() {
        w.failed(2000)
        assertFalse(w.starting)
        assertNull(w.check(2000, inCall = false, free = false)) // an incoming call rings
        assertEquals(Due.EndOnly, w.check(2500, inCall = false, free = true))
    }

    @Test fun dialThatGivesUpIsReportedAtOnce() {
        w.check(1500, inCall = true, free = false)
        assertTrue(w.ended(2000, wasActive = true))
        assertEquals(Due.Report, w.check(2500, inCall = false, free = true))
    }

    @Test fun endSeenOnlyByTheTrackerStillReports() {
        assertTrue(w.ended(2000, wasActive = true))
        assertEquals(Due.Report, w.check(2000, inCall = false, free = true))
    }

    @Test fun heldCallEndingIsPassedOn() {
        w.check(2000, inCall = true, free = false)
        assertFalse(w.ended(5000, wasActive = true))
        assertFalse(w.watching)
    }

    @Test fun anotherRingEndingKeepsTheWatch() {
        assertFalse(w.ended(2000, wasActive = false))
        assertTrue(w.starting)
    }

    @Test fun realEndServesForAFailedDial() {
        w.failed(1000)
        assertFalse(w.ended(1100, wasActive = false))
        assertFalse(w.watching)
    }
}
