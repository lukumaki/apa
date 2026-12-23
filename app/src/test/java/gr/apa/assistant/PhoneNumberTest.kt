package gr.apa.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneNumberTest {
    @Test fun keepsDigitsAndLeadingPlus() {
        assertEquals("+302101234567", dialDigits("+30 210 123 4567"))
        assertEquals("2101234567", dialDigits("210-123-4567"))
        assertEquals("2101234567", dialDigits("(210) 123.4567"))
    }

    @Test fun addsPlusToGreekCountryCode() {
        assertEquals("+302101234567", dialDigits("30 210 123 4567"))
        assertEquals("+306900000000", dialDigits("306900000000"))
        assertEquals("3012345678", dialDigits("3012345678")) // not a Greek number after 30: left alone
        assertTrue(isPhoneNumber("30 210 123 4567"))
    }

    @Test fun acceptsPhoneShapes() {
        for (n in listOf("210 123 4567", "6900000000", "8011000000", "+44 20 7946 0000", "0030 2101234567", "112", "11888"))
            assertTrue(n, isPhoneNumber(n))
    }

    @Test fun refusesNotesKeptAsContacts() { // made-up ID, tax, insurance and PIN values
        for (n in listOf("01019000000", "123456789", "1234567", "1024", "555ε000"))
            assertFalse(n, isPhoneNumber(n))
    }

    @Test fun refusesServiceCodesAndPauses() {
        assertNull(dialDigits("*21*6900123456#")) // call-forwarding code
        assertNull(dialDigits("#06#"))             // IMEI code
        assertNull(dialDigits("6900,1234"))        // pause would dial on
        assertNull(dialDigits("6900;1"))
    }

    @Test fun refusesEmptyLettersAndTooShort() {
        assertNull(dialDigits(""))
        assertNull(dialDigits("   "))
        assertNull(dialDigits("+"))
        assertNull(dialDigits("Μαρία"))
        assertNull(dialDigits("12"))
        assertNull(dialDigits("+30+210123456"))
    }
}
