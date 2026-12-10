package gr.apa.assistant.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MenuTest {
    private val d = Dialog(ContactBook { emptyList() }, { emptyList() }, { emptyList() })

    @Test fun onlyTheMenuPhraseOpensTheMenu() {
        assertEquals(Command.Menu, parse("Κεντρικό μενού"))
        assertNotEquals(Command.Menu, parse("άνοιξε μενού"))
    }

    @Test fun saysTheMenuThenListensForACommand() {
        d.on(Event.Woke)
        assertEquals(listOf(Effect.Say(MENU), Effect.Listen()), d.on(Event.Heard("κεντρικό μενού")))
        assertEquals(Effect.PauseMedia, d.on(Event.Heard("παύση")).last())
    }

    // Every command the menu teaches must really be understood.
    @Test fun everyCommandInTheMenuWorks() {
        val quoted = Regex("«([^»]+)»").findAll(MENU).map { it.groupValues[1] }.toList()
        quoted.forEach { said ->
            val heard = if (said == "κάλεσε") "κάλεσε Γιώργο" else said
            assertTrue(said, parse(heard) !is Command.Unknown)
        }
    }
}
