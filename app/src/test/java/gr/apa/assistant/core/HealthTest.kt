package gr.apa.assistant.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HealthTest {
    @Test fun runningWithAllPermissionsSaysNothing() = assertNull(healthWarning(true, emptyList()))

    @Test fun stoppedServiceOrMissingPermissionWarns() {
        val text = "Ο βοηθός είναι κλειστός. Ζητήστε βοήθεια."
        assertEquals(text, healthWarning(false, emptyList()))
        assertEquals(text, healthWarning(true, listOf("android.permission.READ_CALL_LOG")))
    }

    @Test fun helpersKeepSlotOrderAndUseTheNumberWithoutAName() {
        val names = mapOf("1002" to "Νίκος Δοκιμή")
        val helpers = helperContacts(listOf("1001", "1002"), names::get)
        assertEquals(listOf("1 0 0 1", "Νίκος Δοκιμή"), helpers.map { it.displayName })
        assertEquals(listOf("1001", "1002"), helpers.map { it.phoneNumber })
    }

    @Test fun formattedNumberWithoutANameIsSpokenDigitByDigit() {
        val helper = helperContacts(listOf("690 000-1234")) { null }.single()
        assertEquals("6 9 0 0 0 0 1 2 3 4", helper.displayName)
        assertEquals("690 000-1234", helper.phoneNumber)
    }

    @Test fun emptyBlankAndRepeatedSlotsAreSkipped() {
        assertEquals(listOf("1002"), helperContacts(listOf(null, "1002")) { null }.map { it.phoneNumber })
        assertEquals(emptyList<String>(), helperContacts(listOf("", null)) { null }.map { it.phoneNumber })
        assertEquals(listOf("1001"), helperContacts(listOf("1001", "1001")) { null }.map { it.phoneNumber })
    }

    @Test fun warningWaitsForTheEndOfACallAndIsKeptOnce() {
        val dialog = Dialog(ContactBook { emptyList() }, { emptyList() }, { emptyList() })
        dialog.on(Event.CallActive)
        dialog.warn(APA_OFF)
        dialog.warn(APA_OFF)
        assertEquals(emptyList<Effect>(), dialog.release())
        assertEquals(listOf(Effect.Say(APA_OFF, sms = true)), dialog.on(Event.CallEnded))
    }
}
