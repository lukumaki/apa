package gr.apa.assistant.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecognizerRankTest {
    private fun s(name: String, default: Boolean = false, device: Boolean = false, online: Boolean = false, install: Boolean = false) =
        Support(name, default, device, online, install)

    @Test
    fun `default that does Greek wins`() {
        val all = listOf(s("other", device = true), s("default", default = true, online = true))
        assertEquals("default", bestGreek(all))
    }

    @Test
    fun `default that refuses Greek is skipped, on-device wins over online`() {
        // The Teclast P50 case: the default refuses el-GR, Speech Services has it on the device.
        val all = listOf(s("aiai", default = true), s("online", online = true), s("tts", device = true))
        assertEquals("tts", bestGreek(all))
    }

    @Test
    fun `online beats a pack that must be downloaded`() {
        val all = listOf(s("pack", install = true), s("online", online = true))
        assertEquals("online", bestGreek(all))
    }

    @Test
    fun `nothing supports Greek gives null`() {
        assertNull(bestGreek(listOf(s("default", default = true))))
    }
}

class TryOrderTest {
    private val a = "aiai"
    private val t = "tts"

    @Test
    fun `saved service goes first`() {
        assertEquals(listOf(t, a), tryOrder(listOf(a, t), saved = t, listed = null, refusers = listOf(a)))
    }

    @Test
    fun `refusers go last and a missing saved service is ignored`() {
        assertEquals(listOf(t, a), tryOrder(listOf(a, t), saved = "gone", listed = null, refusers = listOf(a)))
    }
}
