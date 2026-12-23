package gr.apa.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneNumberTest {
    @Test fun keepsDigitsAndLeadingPlus() {
        assertEquals("+302101234567", dialDigits("+30 210 123 4567"))
        assertEquals("2101234567", dialDigits("210-123-4567"))
        assertEquals("2101234567", dialDigits("(210) 123.4567"))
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
