package gr.apa.assistant.core

import org.junit.Assert.assertEquals
import org.junit.Test

class PausesTest {
    @Test fun lineBreaksBecomePauses() {
        assertEquals(
            listOf(SpeechPart("κάλεσε", 700), SpeechPart("με το όνομα.", 1400), SpeechPart("Τέλος.", 0)),
            speechParts("κάλεσε\nμε το όνομα.\n\nΤέλος."),
        )
    }

    @Test fun plainTextIsOnePart() {
        assertEquals(listOf(SpeechPart("Ακούω", 0)), speechParts("Ακούω"))
        assertEquals(listOf(SpeechPart("", 0)), speechParts(""))
    }
}
