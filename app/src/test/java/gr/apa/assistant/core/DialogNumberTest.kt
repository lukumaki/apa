package gr.apa.assistant.core

import gr.apa.assistant.core.Effect.Say
import gr.apa.assistant.core.Event.Heard
import gr.apa.assistant.core.Event.Woke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DialogNumberTest {
    private val people = grouped(listOf(
        PhoneRow(1, "Μαρία Δοκιμή", "6900000001", 2),
        PhoneRow(1, "Μαρία Δοκιμή", "2100000002", 1),
        PhoneRow(1, "Μαρία Δοκιμή", "210 000 0002", 3), // same number again
        PhoneRow(1, "Μαρία Δοκιμή", "2100000009", 4), // fax
        PhoneRow(2, "Κλινική", "2100001111", 3),
        PhoneRow(2, "Κλινική", "2100002222", 3),
        PhoneRow(2, "Κλινική", "2100003333", 3),
        PhoneRow(2, "Κλινική", "6900004444", 2),
        PhoneRow(3, "Νίκος", "6900000005", 2),
        PhoneRow(4, "Ασθενοφόρο", "166", 3),
        PhoneRow(4, "Ασθενοφόρο", "2100000006", 1),
    ))
    private val d = Dialog(ContactBook { people }, { emptyList() }, { emptyList() })

    private fun dials(fx: List<Effect>) = fx.filterIsInstance<Effect.Dial>()
    private fun said(fx: List<Effect>) = fx.filterIsInstance<Say>().joinToString(" ") { it.text }
    private fun hear(vararg t: String) = t.map { d.on(Heard(it)) }.last()
    private fun start(t: String): List<Effect> { d.on(Woke); return hear(t) }

    @Test fun onePersonOneContactWithoutFaxOrRepeats() {
        assertEquals(4, people.size)
        assertEquals(listOf("κινητό", "σπίτι"), people[0].numbers.map { it.label })
    }

    @Test fun asksWhichNumberThenStillNeedsYes() {
        val q = said(start("κάλεσε Μαρία"))
        assertTrue(q, q == "Σε ποιον αριθμό να καλέσω: Μαρία Δοκιμή; κινητό; σπίτι;")
        val confirm = hear("σπίτι")
        assertTrue(dials(confirm).isEmpty()); assertTrue(said(confirm).contains("Μαρία Δοκιμή, σπίτι"))
        assertEquals(listOf(Effect.Dial("2100000002")), dials(hear("ναι")))
    }

    @Test fun typeWordChooses() {
        start("κάλεσε Μαρία"); assertTrue(said(hear("στο κινητό")).contains("Μαρία Δοκιμή, κινητό"))
        assertEquals(listOf(Effect.Dial("6900000001")), dials(hear("ναι")))
    }

    @Test fun yesNeverPicksANumberAndNoCancels() {
        start("κάλεσε Μαρία"); assertTrue(dials(hear("ναι")).isEmpty())
        assertEquals("Ακυρώθηκε.", said(hear("όχι")))
        assertTrue(dials(hear("ναι")).isEmpty())
    }

    @Test fun sameTypeIsToldApartByOrder() {
        val q = said(start("κάλεσε Κλινική"))
        assertTrue(q, q.endsWith("πρώτο εργασία; δεύτερο εργασία; τρίτο εργασία; κινητό;"))
        assertTrue(said(hear("δουλειά")).startsWith("Σε ποιον")) // three match: asked again
        hear("δεύτερο εργασία"); assertEquals(listOf(Effect.Dial("2100002222")), dials(hear("ναι")))
    }

    @Test fun oneNumberIsNotAsked() { assertTrue(said(start("κάλεσε Νίκος")).startsWith("Να καλέσω")) }

    @Test fun emergencyIsNotAsked() { assertTrue(said(start("ασθενοφόρο")).startsWith("Να καλέσω")) }

    @Test fun spokenNumberIsDialledAsSaid() {
        assertTrue(said(start("κάλεσε 2100000002")).startsWith("Να καλέσω"))
        assertEquals(listOf(Effect.Dial("2100000002")), dials(hear("ναι")))
    }
}
