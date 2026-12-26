package io.github.dsjohnny.oskv

import io.github.dsjohnny.oskv.SpokenReview.Decision
import io.github.dsjohnny.oskv.SpokenReview.Kind
import org.junit.Assert.assertEquals
import org.junit.Test

class SpokenReviewTest {
    private fun review(kind: Kind = Kind.ORDINARY) = SpokenReview(7L, kind, 120L)

    @Test fun cuesDescribeTheActionWithoutReadingPrivateData() {
        val prompts = SpokenCue.Prompt
        assertEquals(SpokenCue.Prompt.CALCULATOR, prompts.forCommand(VoiceCommand.Open("calculatrice")))
        assertEquals(SpokenCue.Prompt.OPEN, prompts.forCommand(VoiceCommand.Open("private app name")))
        assertEquals(SpokenCue.Prompt.SEARCH, prompts.forCommand(VoiceCommand.Search("private terms")))
        assertEquals(SpokenCue.Prompt.TOUCH, prompts.forCommand(VoiceCommand.Dictate("private text")))
        assertEquals(SpokenCue.Prompt.LOUDER, prompts.forCommand(VoiceCommand.Media(MediaAction.VOLUME_UP)))
    }

    @Test fun neverDispatchesTwice() {
        val proposal = review()
        assertEquals(Decision.ACCEPT, proposal.answer(7, "Oui !", 500))
        assertEquals(Decision.EXPIRED, proposal.answer(7, "oui", 502))
    }

    @Test fun cannotCarryOverOrExtendApproval() {
        val proposal = review()
        assertEquals(Decision.EXPIRED, proposal.answer(6, "oui", 121))
        assertEquals(Decision.EXPIRED, proposal.answer(7, "oui", 119))
        assertEquals(Decision.EXPIRED, proposal.answer(7, "oui", 15_120))
        assertEquals(Decision.ACCEPT, review().answer(7, "je confirme", 15_119))
    }

    @Test fun rejectsCompoundAndNegativeAnswers() {
        for (text in listOf("non oui", "oui mais non", "je ne confirme pas", "oui envoie", "ouvre oui", "")) {
            assertEquals(Decision.REPEAT, review().answer(7, text, 250))
        }
    }

    @Test fun aSearchRequiresExplicitConsent() {
        val request = review(Kind.EXPLICIT)
        assertEquals(Decision.REPEAT, request.answer(7, "oui", 123))
        assertEquals(Decision.ACCEPT, request.answer(7, "Oui, je confirme.", 456))
    }

    @Test fun tapsAndDictationStayManual() {
        for (command in listOf(VoiceCommand.Tap("OK"), VoiceCommand.Dictate("oui"))) {
            val request = review(SpokenReview.kindFor(command))
            assertEquals(Kind.TOUCH, request.kind)
            assertEquals(Decision.REPEAT, request.answer(7, "je confirme", 230))
            assertEquals(Decision.CANCEL, request.answer(7, "annule", 231))
        }
    }

    @Test fun stopAndCancelConsumeAnyKind() {
        for (kind in Kind.entries) {
            val request = review(kind)
            assertEquals(Decision.STOP, request.answer(7, "Stop", 230))
            assertEquals(Decision.EXPIRED, request.answer(7, "oui", 231))
            assertEquals(Decision.CANCEL, review(kind).answer(7, "Non", 530))
        }
    }
}
