package gr.apa.assistant.core

import gr.apa.assistant.core.Effect.Say
import gr.apa.assistant.core.Event.Heard
import gr.apa.assistant.core.Event.HeardNothing
import gr.apa.assistant.core.Event.Woke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class DialogCallTest {
    private val book = ContactBook { listOf(contact("Μαρία Δοκιμή", "1"), contact("Γιώργος Άλφα", "2"), contact("Γιώργος Βήτα", "3")) }
    private fun dialog(missed: List<Missed> = emptyList()) = Dialog(book, { missed }, { emptyList() })
    private val d = dialog()

    private fun dials(fx: List<Effect>) = fx.filterIsInstance<Effect.Dial>()
    private fun said(fx: List<Effect>) = fx.filterIsInstance<Say>().joinToString(" ") { it.text }
    private fun asks(fx: List<Effect>) = fx.lastOrNull() is Effect.Listen

    @Test fun wakeListens() { assertTrue(asks(d.on(Woke))) }

    @Test fun callNeedsYes() {
        d.on(Woke); val q = d.on(Heard("κάλεσε Μαρία"))
        assertTrue(dials(q).isEmpty()); assertTrue(asks(q)); assertTrue(said(q).contains("Μαρία Δοκιμή"))
        val yes = d.on(Heard("ναι"))
        assertEquals(listOf(Effect.Dial("1")), dials(yes)); assertTrue(said(yes).contains("Μαρία Δοκιμή"))
        assertTrue(d.on(Heard("ναι")).isEmpty()) // question is closed
    }

    @Test fun noteLikeNameReadsTheNumberFirst() {
        fun ask(name: String): String {
            val d = Dialog(ContactBook { listOf(contact(name, "6900000000")) }, { emptyList() }, { emptyList() })
            d.on(Woke)
            return said(d.on(Heard("κάλεσε Γιάννη")))
        }
        for (n in listOf("Γιάννης ΙΚΑ", "Γιάννης #ΑΜΚΑ", "πιν Γιάννης", "Γιάννης ΑΦΜ", "Γιάννης PIN",
            "Γιάννης ΚΩΔΙΚΟΣ", "Γιάννης λογαριασμός", "Γιάννης ΜΕΓΕΘΟΣ", "Γιάννης γενέθλια"))
            assertTrue("$n -> ${ask(n)}", ask(n).contains("ίσως δεν είναι τηλέφωνο") && ask(n).contains("6 9 0 0"))
        ask("Γιάννης Νίκα").let { assertTrue(it, it.startsWith("Να καλέσω") && !it.contains("Προσοχή")) }
    }

    @Test fun noCancels() {
        d.on(Woke); d.on(Heard("κάλεσε Μαρία")); val no = d.on(Heard("όχι"))
        assertEquals(listOf<Effect>(Say("Ακυρώθηκε.")), no)
        assertTrue(dials(d.on(Heard("ναι"))).isEmpty())
    }

    @Test fun noisyAnswerNeverDials() {
        d.on(Woke); val q = d.on(Heard("κάλεσε Μαρία"))
        val first = d.on(Heard("ναι όχι"))
        assertEquals(q, first) // repeated once
        val second = d.on(HeardNothing)
        assertEquals(listOf<Effect>(Say("Ακυρώθηκε.")), second)
        assertTrue(dials(d.on(Heard("ναι"))).isEmpty())
    }

    @Test fun ambiguousAsksByVoiceThenConfirms() {
        d.on(Woke); val q = d.on(Heard("κάλεσε Γιώργο"))
        assertTrue(said(q).contains("Γιώργος Άλφα")); assertTrue(said(q).contains("Γιώργος Βήτα")); assertTrue(asks(q))
        assertTrue(dials(d.on(Heard("ναι"))).isEmpty()) // yes is not a choice
        val confirm = d.on(Heard("δύο"))
        assertTrue(dials(confirm).isEmpty()); assertTrue(said(confirm).contains("Γιώργος Βήτα")); assertTrue(asks(confirm))
        assertEquals(confirm, d.on(HeardNothing)) // the new question gets its own repeat
        assertEquals(listOf(Effect.Dial("3")), dials(d.on(Heard("ναι"))))
    }

    @Test fun outOfRangeChoiceAndMoreThanThreeNames() {
        val many = Dialog(ContactBook { listOf("Άλφα", "Βήτα", "Γάμμα", "Δέλτα").mapIndexed { i, s -> contact("Γιώργος $s", "$i") } }, { emptyList() }, { emptyList() })
        many.on(Woke); val q = many.on(Heard("κάλεσε Γιώργο"))
        assertEquals(3, Regex("Γιώργος").findAll(said(q)).count()) // only answers one to three exist
        d.on(Woke); d.on(Heard("κάλεσε Γιώργο"))
        val bad = d.on(Heard("τρία"))
        assertTrue(dials(bad).isEmpty()); assertTrue(asks(bad))
    }

    @Test fun stopInAnyState() {
        val stopped = listOf(Say("Σταμάτησα."), Effect.StopMedia)
        assertEquals(stopped, d.on(Heard("σταμάτα")))
        d.on(Woke); assertEquals(stopped, d.on(Heard("σταμάτα")))
        d.on(Woke); d.on(Heard("κάλεσε Μαρία")); assertEquals(stopped, d.on(Heard("σταμάτα")))
        assertTrue(dials(d.on(Heard("ναι"))).isEmpty())
        d.on(Woke); d.on(Heard("κάλεσε Γιώργο")); assertEquals(stopped, d.on(Heard("σταμάτα")))
        assertTrue(d.on(Heard("ένα")).isEmpty())
    }

    @Test fun wakeDropsPendingQuestion() {
        d.on(Woke); d.on(Heard("κάλεσε Μαρία")); d.on(Woke)
        assertTrue(dials(d.on(Heard("ναι"))).isEmpty())
    }

    @Test fun missedCallsAreRead() {
        val m = dialog(listOf(Missed(Caller("Μαρία Δοκιμή", "1"), "10:15"), Missed(Caller(null, "6900"), "11:20")))
        m.on(Woke); val fx = m.on(Heard("άνοιξε αναπάντητες"))
        for (t in listOf("Μαρία Δοκιμή", "10:15", "6 9 0 0", "11:20")) assertTrue(t, said(fx).contains(t))
        assertTrue(dials(fx).isEmpty())
    }

    @Test fun missedCallsCutOffAreSaidLater() {
        val m = dialog(listOf(Missed(Caller(null, "1"), "10:15", 2000L), Missed(Caller(null, "2"), "11:20", 1000L)))
        m.on(Woke); val fx = m.on(Heard("άνοιξε αναπάντητες"))
        m.hold(fx.filter { it is Say && it.sms }) // what the service does when speech is cancelled
        val later = said(m.release())
        assertTrue(later.contains("10:15") && later.contains("11:20"))
    }

    @Test fun onlyNewMissedCallsAreReadAfterTheFirstTime() {
        val calls = listOf(Missed(Caller(null, "1"), "10:15", 2000L), Missed(Caller(null, "2"), "11:20", 1000L))
        var seen = 0L
        val m = Dialog(book, { calls }, { emptyList() }, seenUntil = { seen }, markSeen = { seen = it })
        m.on(Woke); val first = m.on(Heard("άνοιξε αναπάντητες"))
        assertTrue(said(first).contains("10:15") && said(first).contains("11:20"))
        assertEquals(2000L, seen)
        m.on(Woke); val second = m.on(Heard("άνοιξε αναπάντητες"))
        assertEquals("Δεν έχεις νέες αναπάντητες κλήσεις.", said(second))
    }

    @Test fun aCallerWhoRangOftenDoesNotHideTheOthers() {
        val often = (1..6).map { Missed(Caller(null, "2"), "11:2$it", 2000L + it) }.reversed()
        val m = dialog(often + Missed(Caller(null, "1"), "10:15", 1000L))
        m.on(Woke); val fx = m.on(Heard("άνοιξε αναπάντητες"))
        assertEquals(2, fx.size)
        assertTrue(said(fx).contains("11:26, 6 φορές") && said(fx).contains("10:15"))
    }

    @Test fun unknownSpeechIsAskedAgainOnce() {
        val unknown = Heard("άνοιξε το youtube")
        for (second in listOf(unknown, HeardNothing)) {
            d.on(Woke); val first = d.on(unknown)
            assertEquals("Αυτό δεν μπορώ να το κάνω ακόμη. Πες κάτι άλλο.", said(first)); assertTrue(asks(first))
            assertEquals(listOf<Effect>(Say("Ακυρώθηκε.")), d.on(second))
            assertTrue(d.on(Heard("κάλεσε Μαρία")).isEmpty())
        }
        d.on(Woke); d.on(HeardNothing)
        assertEquals(listOf<Effect>(Say("Ακυρώθηκε.")), d.on(unknown))
        d.on(Woke); d.on(unknown)
        assertTrue(said(d.on(Heard("κάλεσε Μαρία"))).contains("Μαρία Δοκιμή")) // the second try works
    }

    @Test fun unreadableListsSayWhyAndNeverSoundEmpty() {
        for ((error, why) in listOf(SecurityException() to "Δεν έχω άδεια για", IllegalStateException() to "Δεν μπόρεσα να διαβάσω",
            IllegalArgumentException() to "Δεν μπόρεσα να διαβάσω", NullPointerException() to "Δεν μπόρεσα να διαβάσω")) {
            val broken = Dialog(ContactBook { throw error }, { throw error }, { emptyList() })
            broken.on(Woke)
            assertEquals(listOf<Effect>(Say("$why τις επαφές.")), broken.on(Heard("κάλεσε Μαρία")))
            broken.on(Woke)
            assertEquals(listOf<Effect>(Say("$why το ιστορικό κλήσεων.")), broken.on(Heard("άνοιξε αναπάντητες")))
        }
    }

    @Test fun missedCallTimeHasADateOnlyForOtherDays() {
        val now = ZonedDateTime.of(2026, 12, 5, 18, 0, 0, 0, ZoneId.of("Europe/Athens"))
        assertEquals("09:05", spokenTime(now.withHour(9).withMinute(5).toInstant().toEpochMilli(), now))
        assertEquals("4 Δεκεμβρίου, 18:00", spokenTime(now.minusDays(1).toInstant().toEpochMilli(), now))
    }

    @Test fun everyFailureSpeaks() {
        fun after(text: String) = dialog().run { on(Woke); on(Heard(text)) }
        assertTrue(said(after("κάλεσε Ξενοφών")).isNotEmpty())
        assertTrue(said(after("αναπάντητες")).isNotEmpty())
        d.on(Woke)
        val first = d.on(HeardNothing)
        assertTrue(said(first).isNotEmpty()); assertTrue(asks(first))
        assertEquals("Ακυρώθηκε.", said(d.on(HeardNothing)))
        assertTrue(d.on(HeardNothing).isEmpty())
    }
}
