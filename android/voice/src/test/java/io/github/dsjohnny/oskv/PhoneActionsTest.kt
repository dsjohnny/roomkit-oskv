package io.github.dsjohnny.oskv

import org.junit.Assert.*
import org.junit.Test

class PhoneActionsTest {
    private val friend = VoiceContact("Camille", "0653980000", true)
    private val call = Communication.Call("camille")
    private fun choose(request: Communication, allowed: Boolean = true, entry: VoiceContact? = friend) =
        PhoneActions.choose(request, allowed) { name -> entry?.takeIf { normalizeVoice(it.alias) == name } }

    @Test fun directRequiresOptInAndPermissionAndAnExactName() {
        assertEquals(PhoneMode.CALL, choose(call)?.mode)
        assertEquals(PhoneMode.DIAL, choose(call, false)?.mode)
        assertEquals(PhoneMode.DIAL, choose(call, entry = friend.copy(directCall = false))?.mode)
        assertNull(choose(call, entry = null))
        assertNull(choose(Communication.Call("cam")))
        assertEquals(PhoneMode.DIAL, choose(Communication.Call(friend.number))?.mode)
        assertEquals(PhoneMode.DIAL, choose(Communication.Call("+33653980000"))?.mode)
        assertEquals(PhoneMode.SMS, choose(Communication.Sms("camille", "appelle papa"))?.mode)
    }

    @Test fun directIsRestrictedToTheConfiguredFrenchRanges() {
        for (number in listOf("0100000000", "+33700000000", "0900000000")) {
            assertTrue(number, PhoneActions.eligibleForDirect(number))
        }
        for (number in listOf("+440000000000", "0800000000", "+33800000000", "112", "17",
            "0653980000#", "0653980000,1", "065398000", "+330653980000", "0000000000")) {
            assertFalse(number, PhoneActions.eligibleForDirect(number))
        }
    }

    @Test fun editsAndPermissionChangesInvalidateAPendingTarget() {
        val reviewed = choose(call)!!
        assertNotEquals(reviewed, choose(call, entry = friend.copy(number = "0653980001")))
        assertNotEquals(reviewed, choose(call, entry = friend.copy(directCall = false)))
        assertNotEquals(reviewed, choose(call, false))
        assertFalse(reviewed.toString().contains(friend.number))
        assertFalse(reviewed.toString().contains(friend.alias))
    }

    @Test fun reviewRequiresAnIndependentExplicitAnswer() {
        for (phrase in listOf("appelle Camille", "envoie un message à Camille", "minuteur de cinq minutes",
            "réveil à sept heures trente", "itinéraire vers Lyon")) {
            val command = requireNotNull(parseVoice(phrase)) { phrase }
            val kind = SpokenReview.kindFor(command)
            assertEquals(SpokenReview.Kind.EXPLICIT, kind)
            val review = SpokenReview(5, kind, 100)
            assertEquals(SpokenReview.Decision.REPEAT, review.answer(5, "oui", 150))
            assertEquals(SpokenReview.Decision.ACCEPT, review.answer(5, "je confirme", 230))
            assertEquals(SpokenReview.Decision.EXPIRED, review.answer(5, "je confirme", 235))
        }
    }

    @Test fun promptsDifferAndDoNotDiscloseTheMessage() {
        val command = VoiceCommand.Communicate(call)
        assertEquals(SpokenCue.Prompt.DIAL, SpokenCue.Prompt.forCommand(command))
        assertEquals(SpokenCue.Prompt.CALL, SpokenCue.Prompt.forCommand(command, true))
        val draft = parseVoice("envoie un message à Camille pour lui dire que je confirme")
        assertEquals(VoiceCommand.Communicate(Communication.Sms("camille", "je confirme")), draft)
        assertEquals(SpokenCue.Prompt.SMS, SpokenCue.Prompt.forCommand(draft!!))
        assertEquals(VoiceCommand.Dictate("appelle Camille"), parseVoice("dicte appelle Camille"))
        assertEquals(VoiceCommand.Search("appelle Camille"), parseVoice("cherche appelle Camille"))
    }

    @Test fun protectCommonPhoneAndSmsPackagesFromGenericTaps() {
        for (pkg in listOf("com.android.mms", "com.samsung.android.messaging",
            "com.google.android.apps.messaging", "com.samsung.android.dialer", "com.android.incallui")) {
            assertTrue(ScreenGuard.restricted(pkg, "oskv"))
        }
    }
}
