package gr.apa.assistant.core

import org.junit.Assert.assertEquals
import org.junit.Test

class SetupCheckTest {
    @Test
    fun `all fine says so`() {
        assertEquals("Όλοι οι έλεγχοι είναι εντάξει.", checkSummary(listOf(Check("SIM", true))))
    }

    @Test
    fun `failed items are named`() {
        val checks = listOf(Check("Πτήσης ανοιχτή", false), Check("SIM", true), Check("Χωρίς Ελληνικά", false))
        assertEquals("Χρειάζεται διόρθωση: Πτήσης ανοιχτή. Χωρίς Ελληνικά", checkSummary(checks))
    }
}
