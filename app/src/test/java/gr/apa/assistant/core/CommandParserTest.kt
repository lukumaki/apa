package gr.apa.assistant.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandParserTest {
    @Test fun commands() {
        assertEquals(Command.Call("μαρια"), parse("Κάλεσε Μαρία"))
        assertEquals(Command.Call("μαρια"), parse("κάλεσε τηλέφωνο τη Μαρία"))
        for (t in listOf("πάρε τον Γιώργο", "κλήση Μαρία", "βοηθός", "τηλεόραση")) assertTrue(t, parse(t) is Command.Unknown)
        for (t in listOf("θέλω βοήθεια", "Χρειάζομαι βοήθεια")) assertEquals(Command.Help, parse(t))
        for (t in listOf("σταμάτα τηλεόραση", "Σταμάτα τον βοηθό.")) assertEquals(Command.Stop, parse(t))
        assertEquals(Command.RemoteHelp, parse("άνοιξε απομακρυσμένη βοήθεια"))
        assertEquals(Command.Call("γιωργο"), parse("τηλεφώνησε στον Γιώργο"))
        assertEquals(Command.Help, parse("Βοήθεια"))
        assertEquals(Command.Help, parse("Κάλεσε βοήθεια"))
        assertEquals(Command.Stop, parse("σταμάτα"))
        assertEquals(Command.MissedCalls, parse("άνοιξε αναπάντητες")); assertEquals(Command.Notifications, parse("Άνοιξε ειδοποιήσεις"))
        assertTrue(parse("αναπάντητες") is Command.Unknown)
        assertEquals(Command.Yes, parse("Ναι")); assertEquals(Command.No, parse("όχι"))
        assertEquals(Command.Choice(1), parse("δύο"))
        assertEquals(Command.Yes, parse(" Ναι. "))
    }

    @Test fun repeatedWordCountsOnce() {
        assertEquals(Command.Yes, parse("ναι ναι"))
        assertEquals(Command.Yes, parse("Ναι, ναι."))
        assertEquals(Command.No, parse("όχι όχι"))
        assertEquals(Command.Stop, parse("σταμάτα σταμάτα"))
        assertEquals(Command.Stop, parse("σταμάτα σταμάτα σταμάτα"))
        assertEquals(Command.Help, parse("βοήθεια βοήθεια"))
    }

    @Test fun onlyCancelWordsCancel() {
        assertEquals(Command.Stop, parse("σταμάτα σταμάτα"))
        assertEquals(Command.No, parse("όχι άκυρο"))
        assertEquals(Command.No, parse("Άκυρο, όχι."))
        // Mixed no and stop words are a stop, which never rejects a call.
        assertEquals(Command.Stop, parse("όχι άκυρο σταμάτα"))
        assertEquals(Command.Stop, parse("όχι όχι σταμάτα"))
    }

    @Test fun noisyOrFreeSpeechIsUnknown() {
        for (t in listOf("ναι όχι", "ναι ναι όχι", "ναι σταμάτα", "όχι ναι", "ναι εντάξει", "μην πεις σταμάτα τώρα", "καλό καλό απόγευμα","και ναι σήμερα ο καιρός", "άνοιξε το youtube", "καλό απόγευμα"))
            assertTrue(t, parse(t) is Command.Unknown)
    }

    @Test fun digitAnswersAreChoices() {
        assertEquals(Command.Choice(0), parse("1"))
        assertEquals(Command.Choice(1), parse(" 2. "))
        assertEquals(Command.Choice(2), parse("3"))
        for (t in listOf("4", "12", "1555", "1 2")) assertTrue(t, parse(t) is Command.Unknown)
        assertEquals(Command.Call("1555"), parse("κάλεσε 1555"))
    }

    @Test fun openingPhrasesTolerateOneTypo() {
        assertEquals(Command.OpenAssistant, parse("ενοίξε βοηθο"))
        assertEquals(Command.OpenAssistant, parse("Ανοίξε, βοηθώ."))
        assertEquals(Command.Tv, parse("άνοιξε τηλεορασι"))
        // Calls and help are not matched by typo.
        assertTrue(parse("θελω βοηθια") is Command.Unknown)
    }

    @Test fun callWithoutNameIsUnknown() {
        for (t in listOf("", "κάλεσε", "τηλεφώνησε", "κάλεσε τον"))
            assertTrue(t, parse(t) is Command.Unknown)
    }
}
