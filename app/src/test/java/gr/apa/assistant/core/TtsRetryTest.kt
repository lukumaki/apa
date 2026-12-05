package gr.apa.assistant.core

import gr.apa.assistant.core.TtsRetry.Step
import org.junit.Assert.assertEquals
import org.junit.Test

class TtsRetryTest {
    private val r = TtsRetry()

    @Test fun oneRestartPerUtterance() {
        assertEquals(Step.Restart, r.failed("1", starting = false))
        assertEquals(Step.GiveUp, r.failed("1", starting = false))
        assertEquals(Step.Restart, r.failed("2", starting = false))
    }

    @Test fun noSecondRestartWhileOneIsStarting() {
        r.failed("1", starting = false)
        assertEquals(Step.Wait, r.failed("2", starting = true))
        assertEquals(Step.GiveUp, r.failed("2", starting = false))
    }

    @Test fun forgottenUtterancesStartOver() {
        r.failed("1", starting = false)
        r.forget("1")
        assertEquals(Step.Restart, r.failed("1", starting = false))
        r.clear()
        assertEquals(Step.Restart, r.failed("1", starting = false))
    }
}
