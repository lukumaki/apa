package gr.apa.assistant.core

import gr.apa.assistant.ava.Contact

import gr.apa.assistant.core.Effect.Say
import gr.apa.assistant.core.Event.CallEnded
import gr.apa.assistant.core.Event.Heard
import gr.apa.assistant.core.Event.HeardNothing
import gr.apa.assistant.core.Event.IncomingCall
import gr.apa.assistant.core.Event.ListenFailed
import gr.apa.assistant.core.Event.Sms
import gr.apa.assistant.core.Event.Woke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DialogIncomingTest {
    private val book = ContactBook { listOf(contact("Μαρία Δοκιμή", "1")) }
    private fun dialog(vararg helpers: Contact = arrayOf(contact("Νίκος Πρώτος", "7"), contact("Ελένη Δεύτερη", "8"))) =
        Dialog(book, { emptyList() }, { helpers.toList() })
    private val d = dialog()

    private val maria = IncomingCall(Caller("Μαρία", "1"))
    private val sms = Sms(Caller("Άννα", "5"), "γεια")
    private val smsSaid = Say("Μήνυμα από Άννα: γεια", sms = true)

    private fun dials(fx: List<Effect>) = fx.filterIsInstance<Effect.Dial>()
    private fun said(fx: List<Effect>) = fx.filterIsInstance<Say>().joinToString(" ") { it.text }
    // The service placed the pending Dial.
    private fun place(d: Dialog = this.d) { assertNull(d.insteadOfDial(false)); d.actionRun() }
    private fun confirmMaria(d: Dialog = this.d) { d.on(Woke); d.on(Heard("κάλεσε Μαρία")) }

    @Test fun incomingAnswerOrReject() {
        val q = d.on(maria)
        assertEquals("Σε καλεί: Μαρία. Να απαντήσω;", said(q)); assertTrue(q.last() is Effect.Listen)
        assertTrue(Effect.Answer in d.on(Heard("ναι")))
        d.on(CallEnded); d.on(maria)
        val no = d.on(Heard("όχι"))
        assertTrue(Effect.Reject in no); assertTrue(Effect.Answer !in no); assertTrue(said(no).isNotEmpty())
        d.on(maria)
        val silence = d.on(HeardNothing) + d.on(HeardNothing) + d.on(Heard("ναι"))
        assertTrue(Effect.Answer !in silence); assertTrue(Effect.Reject !in silence)
        assertTrue(said(silence).contains("Ακυρώθηκε."))
    }

    @Test fun incomingCallReplacesPendingQuestion() {
        confirmMaria(); d.on(maria)
        val yes = d.on(Heard("ναι"))
        assertTrue(Effect.Answer in yes); assertTrue(dials(yes).isEmpty())
    }

    @Test fun smsIsSpokenAtOnceWhenIdle() { assertEquals(listOf<Effect>(smsSaid), d.on(sms)) }

    @Test fun smsWaitsForPendingQuestion() {
        confirmMaria()
        assertTrue(d.on(sms).isEmpty())
        val yes = d.on(Heard("ναι"))
        assertEquals(listOf(Effect.Dial("1")), dials(yes)); assertTrue(smsSaid !in yes)
        assertTrue(d.on(sms.copy(body = "δύο")).isEmpty()) // still in the call
        assertEquals(listOf<Effect>(smsSaid, Say("Μήνυμα από Άννα: δύο", sms = true)), d.on(CallEnded))
        assertTrue(d.on(CallEnded).isEmpty())
    }

    @Test fun smsWaitsDuringAnsweredCall() {
        d.on(maria); d.on(Heard("ναι"))
        assertTrue(d.on(sms).isEmpty())
        assertEquals(listOf<Effect>(smsSaid), d.on(CallEnded))
    }

    @Test fun smsReadAfterNo() {
        confirmMaria(); d.on(sms)
        assertEquals(listOf(Say("Ακυρώθηκε."), smsSaid), d.on(Heard("όχι")))
    }

    @Test fun smsReadOnWakeAfterFailedDial() {
        confirmMaria(); d.on(sms); d.on(Heard("ναι"))
        assertEquals(listOf(smsSaid, Effect.Listen()), d.on(Woke))
        assertEquals("Ακυρώθηκε.", said(d.on(Heard("όχι"))))
        assertEquals(listOf<Effect>(smsSaid), d.on(sms)) // no longer in a call
    }

    @Test fun smsIsNeverACommand() {
        for (body in listOf("βοήθεια", "ναι", "κάλεσε Μαρία")) {
            val fx = d.on(Sms(Caller(null, "BANK"), body))
            assertEquals(listOf<Effect>(Say("Μήνυμα από BANK: $body", sms = true)), fx)
        }
        confirmMaria()
        assertTrue(d.on(Sms(Caller("Άννα", "5"), "ναι")).isEmpty())
    }

    @Test fun unknownSenders() {
        assertEquals("6 9 0 0", spokenCaller(Caller(null, "6900")))
        assertEquals("BANK", spokenCaller(Caller(null, "BANK")))
        assertEquals("άγνωστος αριθμός", spokenCaller(Caller(null, "")))
        assertEquals("Μαρία", spokenCaller(Caller("Μαρία", "6900")))
    }

    @Test fun smsSpeech() {
        assertEquals("Κωδικός 4 8 2 1 στο σύνδεσμος", spokenSms("Κωδικός 4821 στο https://x.gr/a"))
        assertEquals("σύνδεσμος σύνδεσμος ώρα 123", spokenSms("WWW.x.gr/2024 HTTP://y.gr ώρα 123"))
    }

    @Test fun helpDialsAfterSilence() {
        val q = d.on(Heard("βοήθεια"))
        assertEquals(listOf(Say("Κατάλαβα πως θες να καλέσω βοήθεια. Θα καλέσω: Νίκος Πρώτος.\nΑν έγινε κατά λάθος, πες σταμάτα μετά το «Ακούω».\nΈχεις τέσσερα δευτερόλεπτα, αλλιώς θα πραγματοποιήσω την κλήση."), Effect.Listen(HELP_WAIT_MS)), q)
        val fx = d.on(HeardNothing)
        assertEquals(listOf(Effect.Dial("7")), dials(fx)); assertTrue(said(fx).isNotEmpty())
    }

    @Test fun helpDialsOnNoise() {
        for (noise in listOf("τι", "ναι", "βοήθεια", "ναι όχι", "μην πεις σταμάτα")) {
            val h = dialog(); h.on(Heard("βοήθεια"))
            assertEquals(noise, listOf(Effect.Dial("7")), dials(h.on(Heard(noise))))
        }
    }

    @Test fun helpStops() {
        for (word in listOf("σταμάτα", "όχι", "σταμάτα σταμάτα", "όχι άκυρο", "όχι όχι σταμάτα")) {
            d.on(Heard("βοήθεια"))
            val fx = d.on(Heard(word))
            assertTrue(dials(fx).isEmpty()); assertTrue(said(fx).isNotEmpty())
            assertTrue(dials(d.on(HeardNothing)).isEmpty())
        }
    }

    @Test fun wakeIsIgnoredDuringHelpCountdown() {
        d.on(Heard("βοήθεια"))
        assertTrue(d.helpCountdown); assertTrue(d.on(Woke).isEmpty()); assertTrue(d.helpCountdown)
        assertEquals(listOf(Effect.Dial("7")), dials(d.on(HeardNothing)))
        assertTrue(!d.helpCountdown)
    }

    @Test fun helpAsksAgainOnceWhenListeningFails() {
        d.on(Heard("βοήθεια"))
        val retry = d.on(ListenFailed)
        assertEquals(Effect.Listen(HELP_WAIT_MS), retry.last())
        assertTrue(dials(retry).isEmpty()); assertTrue(d.helpCountdown)
    }

    @Test fun helpIsNotCalledWhenListeningFailsTwice() {
        d.on(Heard("βοήθεια")); d.on(ListenFailed)
        val end = d.on(ListenFailed)
        assertTrue(dials(end).isEmpty()); assertTrue(!d.helpCountdown)
        assertTrue(said(end).contains("Η κλήση ακυρώθηκε"))
    }

    @Test fun helpDropsPendingQuestion() {
        confirmMaria(); d.on(Heard("βοήθεια"))
        assertEquals(listOf(Effect.Dial("7")), dials(d.on(Heard("ναι"))))
        place(); d.on(CallEnded); d.on(Heard("όχι"))
        d.on(Woke) // from a fresh command too
        assertEquals(Effect.Listen(HELP_WAIT_MS), d.on(Heard("βοήθεια")).last())
    }

    @Test fun helpOffersNext() {
        d.on(Heard("βοήθεια")); d.on(HeardNothing); place(); d.on(sms)
        val offer = d.on(CallEnded)
        assertTrue(said(offer).contains("Ελένη Δεύτερη")); assertTrue(offer.last() is Effect.Listen); assertTrue(smsSaid !in offer)
        assertEquals(listOf(Effect.Dial("8")), dials(d.on(Heard("ναι"))))
        place()
        assertEquals(listOf<Effect>(smsSaid), d.on(CallEnded)) // no helper left
    }

    @Test fun wakeAndNewCallDropTheHelperOffer() {
        d.on(Heard("βοήθεια")); d.on(HeardNothing); place(); d.on(Woke); d.on(Heard("όχι")) // failed dial
        confirmMaria(); d.on(Heard("ναι")); place()
        assertTrue(d.on(CallEnded).isEmpty())
    }

    @Test fun callerHangsUpDuringQuestion() {
        d.on(maria); d.on(sms)
        assertEquals(listOf(Say("Η κλήση τελείωσε."), smsSaid), d.on(CallEnded))
        assertTrue(d.on(Heard("ναι")).isEmpty())
    }

    @Test fun smsWaitsWhileRinging() {
        for (answers in listOf(listOf(Heard("σταμάτα")), listOf(HeardNothing, HeardNothing), listOf(Heard("όχι")))) {
            val r = dialog(); r.on(maria); r.on(sms)
            val fx = answers.flatMap { r.on(it) } + r.on(sms) + r.on(Woke) + r.on(Heard("όχι"))
            assertTrue(smsSaid !in fx)
            assertEquals(listOf<Effect>(smsSaid, smsSaid), r.on(CallEnded))
        }
    }

    @Test fun helpDuringRingDoesNotRejectAndAnswersAtTheDialStep() {
        for (before in listOf(emptyList(), listOf(Heard("σταμάτα")))) {
            val r = dialog(); r.on(maria); before.forEach { r.on(it) }; r.on(sms)
            val q = r.on(Heard("βοήθεια"))
            assertTrue(Effect.Reject !in q); assertEquals(Effect.Listen(HELP_WAIT_MS), q.last()); assertTrue(smsSaid !in q)
            assertEquals(listOf(Effect.Dial("7")), dials(r.on(HeardNothing)))
            val instead = r.insteadOfDial(true)!!
            assertEquals(Effect.Answer, instead.last()); assertTrue(dials(instead).isEmpty())
            assertTrue(instead.none { it is Effect.Listen }) // no "ναι" needed
            r.actionRun(); assertTrue(r.on(Event.CallActive).isEmpty())
            val after = r.on(CallEnded)
            assertTrue(said(after).contains("Να καλέσω: Νίκος Πρώτος")); assertTrue(smsSaid !in after)
            assertEquals(listOf(Effect.Dial("7")), dials(r.on(Heard("ναι"))))
            place(r)
            assertTrue(said(r.on(CallEnded)).contains("Ελένη Δεύτερη")) // the chain goes on
        }
    }

    @Test fun ringDuringHelpCountdownIsNotAskedAndIsAnswered() {
        d.on(Heard("βοήθεια"))
        assertTrue(d.on(maria).isEmpty()); assertTrue(d.helpCountdown)
        assertEquals(listOf(Effect.Dial("7")), dials(d.on(HeardNothing)))
        assertEquals(Effect.Answer, d.insteadOfDial(true)!!.last())
    }

    @Test fun ringBeforeTheHelpDialIsPlacedIsAnswered() {
        d.on(Heard("βοήθεια")); d.on(HeardNothing)
        assertTrue(d.helpPending); assertTrue(d.on(maria).isEmpty())
        assertEquals(Effect.Answer, d.insteadOfDial(true)!!.last())
        assertTrue(d.on(maria).isEmpty()) // announced late, while the answer waits: nothing asked
    }

    @Test fun cancellingHelpBringsBackTheRingQuestion() {
        for (word in listOf("σταμάτα", "όχι")) {
            for (ringFirst in listOf(true, false)) {
                val r = dialog()
                if (ringFirst) r.on(maria)
                r.on(Heard("βοήθεια"))
                if (!ringFirst) r.on(maria)
                val fx = r.on(Heard(word))
                assertTrue(said(fx).contains("Σε καλεί")); assertTrue(dials(fx).isEmpty()); assertTrue(Effect.Answer !in fx)
                assertTrue(Effect.Answer in r.on(Heard("ναι")))
                r.actionRun()
                assertTrue(r.on(CallEnded).isEmpty()) // help is off: no helper offered
            }
        }
    }

    @Test fun ringEndingInTheCountdownLeavesHelpRunning() {
        d.on(maria); d.on(Heard("βοήθεια"))
        assertTrue(d.on(CallEnded).isEmpty())
        assertEquals(listOf(Effect.Dial("7")), dials(d.on(HeardNothing)))
        assertNull(d.insteadOfDial(false))
    }

    @Test fun ringEndingBeforeTheHelpDialDoesNotOfferTheNextOverIt() {
        d.on(maria); d.on(Heard("βοήθεια")); d.on(HeardNothing); d.on(sms)
        assertTrue(d.on(CallEnded).isEmpty()) // no question, no SMS: "Καλώ" goes on
        assertTrue(d.release().isEmpty())
        place()
        val after = d.on(CallEnded)
        assertTrue(said(after).contains("Ελένη Δεύτερη")); assertTrue(!said(after).contains("Νίκος"))
    }

    @Test fun failedHelpAnswerOffersTheSameHelperWhenTheRingEnds() {
        d.on(maria); d.on(Heard("βοήθεια")); d.on(HeardNothing); d.on(sms)
        d.insteadOfDial(true); d.actionRun() // failed: no CallActive, still ringing
        assertTrue(d.release().isEmpty())
        assertTrue(said(d.on(CallEnded)).contains("Να καλέσω: Νίκος Πρώτος"))
    }

    @Test fun ringEndingBeforeTheHelpAnswerRunsStillOffersTheHelper() {
        d.on(maria); d.on(Heard("βοήθεια")); d.on(HeardNothing); d.insteadOfDial(true)
        assertTrue(said(d.on(CallEnded)).contains("Να καλέσω: Νίκος Πρώτος"))
    }

    @Test fun ringDuringAHelperOfferKeepsTheOffer() {
        val ways = listOf<List<Event>>(
            emptyList(), listOf(Heard("όχι")), listOf(Heard("σταμάτα")), listOf(HeardNothing, HeardNothing),
            listOf(Heard("ναι"), Event.CallActive), listOf(Woke), listOf(Heard("σταμάτα"), Woke, Heard("όχι")),
        )
        for (answers in ways) {
            for (offered in listOf(true, false)) { // the ring comes with the offer asked, or just before it
                val r = dialog(); r.on(Heard("βοήθεια")); r.on(HeardNothing); place(r)
                if (offered) r.on(CallEnded)
                val q = r.on(maria)
                assertTrue(said(q).contains("Σε καλεί"))
                answers.forEach { r.on(it); r.actionRun() }
                assertTrue("$answers $offered", said(r.on(CallEnded)).contains("Να καλέσω: Ελένη Δεύτερη"))
            }
        }
    }

    @Test fun ringWhileANextHelperDialWaitsIsAnswered() {
        d.on(Heard("βοήθεια")); d.on(HeardNothing); place(); d.on(CallEnded); d.on(Heard("ναι"))
        assertTrue(d.on(maria).isEmpty())
        assertEquals(Effect.Answer, d.insteadOfDial(true)!!.last())
        d.actionRun(); d.on(Event.CallActive)
        assertTrue(said(d.on(CallEnded)).contains("Να καλέσω: Ελένη Δεύτερη"))
    }

    @Test fun ringAnsweredByHandDuringHelpKeepsTheFirstHelper() {
        for (counting in listOf(true, false)) {
            val r = dialog(); r.on(Heard("βοήθεια"))
            if (!counting) { r.on(HeardNothing); r.dialDropped() }
            assertTrue(r.on(Event.CallActive).isEmpty())
            assertTrue(said(r.on(CallEnded)).contains("Να καλέσω: Νίκος Πρώτος"))
        }
    }

    @Test fun newHelpStartsAgainFromTheFirst() {
        d.on(Heard("βοήθεια")); d.on(HeardNothing); place() // failed dial, no CallEnded
        d.on(maria); d.on(Heard("βοήθεια"))
        assertTrue(d.on(CallEnded).isEmpty())
        assertEquals(listOf(Effect.Dial("7")), dials(d.on(HeardNothing)))
    }

    @Test fun helpWithoutHelperDuringRingAsksAboutTheRing() {
        val none = dialog(*emptyArray()); none.on(maria)
        val fx = none.on(Heard("βοήθεια"))
        assertTrue(said(fx).contains("Δεν έχει οριστεί")); assertTrue(said(fx).contains("Σε καλεί"))
        assertTrue(Effect.Reject !in fx)
    }

    @Test fun wakeWhileRingingAsksAgain() {
        for (before in listOf(listOf(Heard("σταμάτα")), listOf(HeardNothing, HeardNothing), emptyList())) {
            for ((word, effect) in listOf("ναι" to Effect.Answer, "όχι" to Effect.Reject)) {
                val r = dialog(); val q = r.on(maria); before.forEach { r.on(it) }; r.on(sms)
                assertEquals(q, r.on(Woke))
                val fx = r.on(Heard(word))
                assertTrue(effect in fx); assertTrue(smsSaid !in fx)
                assertEquals(listOf<Effect>(smsSaid), r.on(CallEnded))
                assertEquals(listOf<Effect>(Effect.Listen()), r.on(Woke)) // ring is over
            }
        }
    }

    @Test fun answeredElsewhereDropsTheQuestion() {
        d.on(maria); d.on(sms)
        assertTrue(d.on(Event.CallActive).isEmpty())
        assertTrue(d.on(Heard("ναι")).isEmpty()); assertTrue(d.on(HeardNothing).isEmpty())
        assertEquals(listOf<Effect>(smsSaid), d.on(CallEnded))
        assertEquals(listOf<Effect>(Effect.Listen()), d.on(Woke)) // no longer ringing
    }

    @Test fun activeCallDropsQuestionAndCountdown() {
        confirmMaria(); d.on(Event.CallActive)
        assertTrue(dials(d.on(Heard("ναι"))).isEmpty())
        d.on(CallEnded); d.on(Heard("βοήθεια")); d.on(Event.CallActive)
        assertTrue(!d.helpCountdown); assertTrue(dials(d.on(HeardNothing)).isEmpty())
    }

    @Test fun helpCallKeepsNextHelperWhenActive() {
        d.on(Heard("βοήθεια")); d.on(HeardNothing); d.on(Event.CallActive)
        assertTrue(said(d.on(CallEnded)).contains("Ελένη Δεύτερη"))
    }

    @Test fun failedAnswerIsAskedAgainOnWake() {
        val q = d.on(maria); d.on(Heard("ναι")) // no CallActive: the phone still rings
        assertEquals(q, d.on(Woke))
        assertTrue(Effect.Answer in d.on(Heard("ναι")))
    }

    @Test fun cutOffSmsIsSpokenAgain() {
        val first = d.on(sms)
        d.hold(first) // a wake cancelled the speech
        assertEquals(listOf(smsSaid, Effect.Listen()), d.on(Woke))
        d.hold(listOf(smsSaid))
        assertTrue(d.release().isEmpty()) // a question is open
        assertEquals(listOf(Say("Ακυρώθηκε."), smsSaid), d.on(Heard("όχι")))
        assertTrue(d.release().isEmpty())
    }

    @Test fun heldSmsKeepsItsPlace() {
        d.on(maria); d.on(sms.copy(body = "δύο")); d.hold(listOf(smsSaid))
        assertEquals(listOf(Say("Η κλήση τελείωσε."), smsSaid, Say("Μήνυμα από Άννα: δύο", sms = true)), d.on(CallEnded))
    }

    @Test fun nonHelpDialIsNeverPlacedOverARingNorAnswersIt() {
        confirmMaria(); d.on(Heard("ναι"))
        assertTrue(!d.helpPending)
        assertEquals(emptyList<Effect>(), d.insteadOfDial(true))
        val fx = d.on(maria)
        assertEquals(Say(NOT_DONE), fx.first()); assertTrue(said(fx).contains("Σε καλεί"))
        assertTrue(Effect.Answer !in fx)
        assertTrue(Say(NOT_DONE) !in d.on(CallEnded))
    }

    @Test fun droppedDialIsNotSaidIntoAnActiveCall() {
        confirmMaria(); d.on(Heard("ναι")); d.dialDropped()
        assertTrue(d.on(Event.CallActive).isEmpty())
        assertEquals(listOf<Effect>(Say(NOT_DONE)), d.on(CallEnded))
        assertTrue(d.on(CallEnded).isEmpty())
    }

    @Test fun helpWithoutHelperSpeaks() {
        val fx = dialog(*emptyArray()).on(Heard("βοήθεια"))
        assertTrue(said(fx).isNotEmpty()); assertTrue(dials(fx).isEmpty()); assertTrue(fx.none { it is Effect.Listen })
    }
}
