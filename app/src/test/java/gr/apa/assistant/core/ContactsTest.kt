package gr.apa.assistant.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ContactsTest {
    @Test fun matching() {
        val book = ContactBook { listOf(contact("Μαρία Δοκιμή","1"), contact("Γιώργος Άλφα","2"), contact("Γιώργος Βήτα","3")) }
        assertEquals("1", (book.find("μαρια") as Match.One).c.phoneNumber)
        assertEquals(setOf("2","3"), (book.find("γιωργο") as Match.Several).all.map { it.phoneNumber }.toSet())
        assertEquals(Match.None, book.find("ξενοφων"))
    }

    @Test fun digitNames() {
        val c = contact("1555", "1555")
        val book = ContactBook { listOf(contact("Μαρία Δοκιμή", "1"), c) }
        val call = parse("κάλεσε 1555")
        assertEquals(Command.Call("1555"), call)
        assertEquals(Match.One(c), book.find((call as Command.Call).name))
        assertEquals(Match.One(c), book.find("15 55"))
        assertEquals(Match.None, book.find("1556"))
    }

    @Test fun accentedAiAndDialytikaNames() {
        val book = ContactBook { listOf(contact("Τσάικος Δέλτα", "7"), contact("Καΐλης Έψιλον", "8"), contact("Μαρία Δοκιμή", "1")) }
        for ((said, name) in listOf("Τσάικο" to "Τσάικος Δέλτα", "Καΐλη" to "Καΐλης Έψιλον")) {
            val c = (book.find((parse("κάλεσε $said") as Command.Call).name) as Match.One).c
            assertEquals(name, c.displayName)
        }
        assertEquals("τσεκος δελτα", contact("Τσάικος Δέλτα", "7").normalizedName)
        assertEquals("κελις εψιλον", contact("Καΐλης Έψιλον", "8").normalizedName)
    }

    @Test fun upperCaseUnaccentedNames() {
        val book = ContactBook { listOf(contact("ΕΙΡΗΝΗ ΓΑΜΜΑ", "5"), contact("ΘΕΜΙΣΤΟΚΛΗΣ", "6"), contact("Μαρία Δοκιμή", "1")) }
        fun number(said: String) = (book.find((parse(said) as Command.Call).name) as Match.One).c.phoneNumber
        assertEquals("5", number("κάλεσε Ειρήνη"))
        assertEquals("6", number("κάλεσε Θεμιστοκλής"))
    }
}
