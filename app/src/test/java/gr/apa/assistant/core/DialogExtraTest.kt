package gr.apa.assistant.core

import gr.apa.assistant.core.Event.Heard
import gr.apa.assistant.core.Event.Woke
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class DialogExtraTest {
    private val now = ZonedDateTime.of(2026, 12, 5, 9, 5, 0, 0, ZoneId.of("Europe/Athens"))
    private val d = Dialog(ContactBook { emptyList() }, { emptyList() }, { emptyList() }, { now })

    @Test fun pausesAndResumes() {
        d.on(Woke)
        assertEquals(listOf(Effect.Say("Παύση."), Effect.PauseMedia), d.on(Heard("Παύση")))
        d.on(Woke)
        assertEquals(listOf(Effect.Say("Συνεχίζω."), Effect.ResumeMedia), d.on(Heard("συνέχισε")))
    }

    @Test fun asksAgainWhenTheStationIsMissing() {
        d.on(Woke)
        d.on(Heard("άνοιξε τηλεόραση"))
        repeat(2) {
            d.on(Heard("meg"))
            assertEquals(
                listOf(Effect.Say("Δεν βρήκα τον σταθμό meg στα αγαπημένα. Πες ξανά τον σταθμό."), Effect.Listen()),
                d.on(Event.StationMissing("meg")),
            )
        }
        assertEquals(listOf<Effect>(Effect.PlayStation("MEGA")), d.on(Heard("MEGA")))
        assertEquals(
            listOf<Effect>(Effect.Say("Δεν βρήκα τον σταθμό MEGA στα αγαπημένα.")),
            d.on(Event.StationMissing("MEGA")),
        )
    }

    @Test fun onlyTheGreekStopWordStops() {
        for (said in listOf("στοπ", "stop")) assertEquals(Command.Unknown(said), parse(said))
    }

    @Test fun remoteHelpReadsTheNumberThenWaits() {
        d.on(Woke)
        val first = d.on(Heard("άνοιξε απομακρυσμένη βοήθεια"))
        assertEquals(listOf(Effect.Say("Ανοίγω την απομακρυσμένη βοήθεια."), Effect.ReadRemoteId), first.take(2))
        assertEquals(Effect.Listen(), first.last())
        assertEquals(Effect.ReadRemoteId, d.on(Heard("επανάληψη")).first())
        // Silence and talk with the helper keep it listening.
        assertEquals(listOf<Effect>(Effect.Listen()), d.on(Event.HeardNothing))
        assertEquals(listOf<Effect>(Effect.Listen()), d.on(Heard("τώρα σου στέλνω")))
        assertEquals(Effect.AcceptRemote, d.on(Heard("σύνδεση")).last())
        assertEquals(Effect.Listen(), d.on(Event.NoRequest).last())
        repeat(5) { d.on(Event.HeardNothing) }
        assertEquals(listOf<Effect>(Effect.Say("Όταν έρθει το αίτημα, πάτα δύο φορές και πες σύνδεση.")), d.on(Event.HeardNothing))
        d.on(Woke)
        assertEquals(Effect.AcceptRemote, d.on(Heard("σύνδεση")).last())
    }

    @Test fun saysWhenThereAreNoNotifications() {
        d.on(Woke)
        assertEquals(listOf<Effect>(Effect.Say("Δεν έχεις ειδοποιήσεις.")), d.on(Heard("άνοιξε ειδοποιήσεις")))
    }

    @Test fun repeatMeansNothingWithoutRemoteHelp() {
        d.on(Woke)
        assertEquals(listOf<Effect>(Effect.Say("Αυτό δεν μπορώ να το κάνω ακόμη.")), d.on(Heard("επανάληψη")))
    }

    @Test fun remoteNumberIsSaidByGroups() {
        assertEquals("Ο αριθμός σύνδεσης είναι: ένα, δύο τρία τέσσερα, πέντε έξι επτά, οκτώ εννέα μηδέν.", spokenRemoteId("1 234 567 890"))
        assertEquals(null, spokenRemoteId("name@ad"))
    }

    @Test fun dayQuestionsAskForTheTimeToo() {
        for (q in listOf("τι ημέρα είναι", "τι μέρα είναι", "τι μέρα είναι σήμερα", "τι ημέρα είναι σήμερα"))
            assertEquals(q, Command.Time, parse(q))
    }

    @Test fun tellsTheTime() {
        d.on(Woke)
        assertEquals(listOf<Effect>(Effect.Say("Σήμερα είναι Σάββατο, 5 Δεκεμβρίου. Η ώρα είναι 09:05.")), d.on(Heard("Τι ώρα είναι;")))
    }

    @Test fun opensTheAssistantAfterSayingSo() {
        for (said in listOf("άνοιξε βοηθό", "Άνοιξε τον βοηθό", "άνοιξε το βοηθό")) {
            d.on(Woke)
            assertEquals(listOf(Effect.Say("Ανοίγω τον βοηθό."), Effect.OpenAssistant), d.on(Heard(said)))
        }
    }

    @Test fun heldSmsIsNotReadIntoTheAssistant() {
        d.on(Woke)
        d.on(Event.Sms(Caller("Μαρία", "1"), "γεια"))
        assertEquals(Effect.OpenAssistant, d.on(Heard("άνοιξε βοηθό")).last())
    }

    @Test fun televisionOpensThenAsksForAStation() {
        for (said in listOf("Άνοιξε τηλεόραση", "άνοιξε την τηλεόραση")) {
            d.on(Woke)
            val fx = d.on(Heard(said))
            assertEquals(Effect.OpenTv, fx[1])
            assertEquals(Effect.Say("Πες μου ποιον σταθμό να επιλέξω."), fx[2])
            assertEquals(Effect.Listen(), fx[3])
        }
        assertEquals(listOf(Effect.PlayStation("ΣΚΑΙ")), d.on(Heard("ΣΚΑΙ")))
        assertEquals(emptyList<Effect>(), d.on(Heard("ΣΚΑΙ"))) // question closed
    }

    @Test fun stopAndNoChooseNoStation() {
        for (said in listOf("σταμάτα", "όχι")) {
            d.on(Woke); d.on(Heard("άνοιξε τηλεόραση"))
            assertEquals(0, d.on(Heard(said)).count { it is Effect.PlayStation })
        }
    }

    @Test fun failedTelevisionClosesTheQuestion() {
        d.on(Woke); d.on(Heard("άνοιξε τηλεόραση")); d.on(Event.TvFailed)
        assertEquals(emptyList<Effect>(), d.on(Heard("ΣΚΑΙ")))
    }

    @Test fun stationNamesIgnoreAccentsAndSpaces() {
        assertEquals(stationKey("ΣΚΑΪ"), stationKey("σκάι"))
        assertEquals(stationKey("ΕΡΤ 1"), stationKey("ερτ1"))
    }

    @Test fun stopAlsoStopsWhatPlaysAfterSayingSo() {
        d.on(Woke)
        assertEquals(listOf(Effect.Say("Σταμάτησα."), Effect.StopMedia), d.on(Heard("σταμάτα")))
    }
}
