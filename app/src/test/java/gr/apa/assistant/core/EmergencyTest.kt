package gr.apa.assistant.core

import gr.apa.assistant.core.Event.Heard
import org.junit.Assert.assertEquals
import org.junit.Test

class EmergencyTest {
    private fun dialog(vararg saved: Pair<String, String>) = Dialog(
        ContactBook { saved.map { contact(it.first, it.second) } }, { emptyList() }, { emptyList() },
    )

    @Test fun eachWordMeansItsService() {
        val said = mapOf(
            "αστυνομία" to Service.Police, "κάλεσε την αστυνομία" to Service.Police, "Φωτιά φωτιά" to Service.Fire,
            "πυροσβεστική" to Service.Fire, "κάλεσε ασθενοφόρο" to Service.Ambulance,
        )
        for ((t, s) in said) assertEquals(t, Command.Emergency(s), parse(t))
    }

    @Test fun savedContactIsAskedThenDialled() {
        val d = dialog("Αστυνομία" to "2101234567")
        assertEquals(Effect.Say("Να καλέσω: Αστυνομία; Πες ναι ή όχι."), d.on(Heard("αστυνομία")).first())
        assertEquals(Effect.Dial("2101234567"), d.on(Heard("ναι")).last())
    }

    @Test fun missingContactUsesTheNumberNotASimilarName() {
        val d = dialog("Αστυνομικός Νίκος" to "6900000000")
        d.on(Heard("αστυνομία"))
        assertEquals(Effect.Dial("100"), d.on(Heard("ναι")).last())
    }

    @Test fun noOrSilenceTwiceDoesNotCall() {
        val no = dialog()
        no.on(Heard("φωτιά"))
        assertEquals(listOf<Effect>(Effect.Say("Ακυρώθηκε.")), no.on(Heard("όχι")))
        val silent = dialog()
        silent.on(Heard("φωτιά"))
        silent.on(Event.HeardNothing)
        assertEquals(listOf<Effect>(Effect.Say("Ακυρώθηκε.")), silent.on(Event.HeardNothing))
    }
}
