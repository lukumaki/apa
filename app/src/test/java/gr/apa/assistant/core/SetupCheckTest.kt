package gr.apa.assistant.core

import org.junit.Assert.assertEquals
import org.junit.Test

private const val APA = "gr.apa.assistant/gr.apa.assistant.ApaService"
private const val ANYDESK = "com.anydesk.adcontrol.ad1/com.anydesk.adcontrol.AccService"
private const val SELECT = "com.google.android.marvin.talkback/com.google.android.accessibility.selecttospeak.SelectToSpeakService"
private const val TALKBACK = "com.google.android.marvin.talkback/com.google.android.marvin.talkback.TalkBackService"

class SetupCheckTest {
    private fun state(id: Id, facts: Facts) = checks(facts).first { it.id == id }.state

    @Test
    fun `all 25 checks are listed in order`() {
        assertEquals(Id.entries.toList(), checks(Facts()).map { it.id })
        assertEquals(25, Id.entries.size)
    }

    @Test
    fun `what cannot be read is never ok`() {
        val unread = checks(Facts())
        assertEquals(emptyList<Check>(), unread.filter { it.state == Status.OK })
    }

    @Test
    fun `AnyDesk is found by its plugin service`() {
        assertEquals(Status.OK, state(Id.ANYDESK, Facts(anydeskInstalled = true, services = "$APA:$ANYDESK")))
        assertEquals(Status.FIX, state(Id.ANYDESK, Facts(anydeskInstalled = true, services = APA)))
    }

    @Test
    fun `Select to Speak is not TalkBack`() {
        val facts = Facts(services = SELECT)
        assertEquals(Status.OK, state(Id.TALKBACK, facts))
        assertEquals(Status.FIX, state(Id.TOUCH_FEATURES, facts.copy(magnification = 0, buttonTargets = "")))
        assertEquals(Status.FIX, state(Id.TALKBACK, Facts(services = TALKBACK)))
    }

    @Test
    fun `APA's own accessibility button is not a conflict`() {
        val facts = Facts(services = APA, magnification = 0, buttonTargets = APA)
        assertEquals(Status.OK, state(Id.TOUCH_FEATURES, facts))
        assertEquals(Status.FIX, state(Id.TOUCH_FEATURES, facts.copy(buttonTargets = "$APA:$SELECT")))
        assertEquals(Status.FIX, state(Id.TOUCH_FEATURES, facts.copy(magnification = 1)))
    }

    @Test
    fun `Greek recognizer fails only when every service refused`() {
        assertEquals(Status.OK, state(Id.RECOGNIZER, Facts(greek = Greek.WORKS)))
        assertEquals(Status.UNKNOWN, state(Id.RECOGNIZER, Facts(greek = null)))
        assertEquals(Status.FIX, state(Id.RECOGNIZER, Facts(greek = Greek.REFUSED)))
    }

    @Test
    fun `swipe lock cannot be told from no lock`() {
        assertEquals(Status.FIX, state(Id.SCREEN_LOCK, Facts(secureLock = true)))
        assertEquals(Status.UNKNOWN, state(Id.SCREEN_LOCK, Facts(secureLock = false)))
    }

    @Test
    fun `wake gestures that are on need fixing`() {
        assertEquals(Status.FIX, state(Id.WAKE_GESTURES, Facts(wakeGestures = listOf(0, 1))))
        assertEquals(Status.UNKNOWN, state(Id.WAKE_GESTURES, Facts(wakeGestures = listOf(null, 0))))
    }

    @Test
    fun `a Greek pack that is only downloadable is not working yet`() {
        val pack = Support("s", isDefault = true, onDevice = false, online = false, installable = true)
        assertEquals(null, greekRecognition(true, false, listOf(pack)))
        assertEquals(Greek.WORKS, greekRecognition(true, false, listOf(pack.copy(online = true))))
        assertEquals(Greek.WORKS, greekRecognition(true, true, listOf(pack)))
        assertEquals(Greek.REFUSED, greekRecognition(false, false, emptyList()))
    }

    @Test
    fun `no all clear while something is unknown`() {
        assertEquals("Ελέγξτε με το χέρι: 1.", checkSummary(listOf(Check(Id.MICROPHONE, Status.UNKNOWN))))
    }

    @Test
    fun `microphone follows the permission`() {
        assertEquals(Status.OK, state(Id.MICROPHONE, Facts(mic = true)))
        assertEquals(Status.FIX, state(Id.MICROPHONE, Facts(mic = false)))
    }

    @Test
    fun `summary counts what needs fixing`() {
        assertEquals("Όλοι οι έλεγχοι είναι εντάξει.", checkSummary(listOf(Check(Id.SIM, Status.OK))))
        assertEquals(
            "Χρειάζονται διόρθωση: 1. Ελέγξτε με το χέρι: 1.",
            checkSummary(listOf(Check(Id.SIM, Status.FIX), Check(Id.MICROPHONE, Status.UNKNOWN))),
        )
    }
}
