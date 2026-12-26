package io.github.dsjohnny.oskv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CommunicationTest {
    private fun expect(command: Communication, vararg phrases: String) {
        for (phrase in phrases) assertEquals(phrase, command, parseCommunication(phrase))
    }

    private fun reject(vararg phrases: String) {
        for (phrase in phrases) assertNull(phrase, parseCommunication(phrase))
    }

    @Test fun callsUseCompleteFavoriteKeys() {
        expect(Communication.Call("camille martin"), "Appelle Camille Martin", "appel camille martin",
            "Call CAMILLE MARTIN.", "Appeler Camille Martin !")
        expect(Communication.Call("jean luc d angelo"), "Appelle Jean-Luc D’Angelo")
        expect(Communication.Call("zoe"), "Appelle Zoé", "call Zoe\u0301")
        expect(Communication.Call("le gall"), "Appelle Le Gall")
        reject("Appelle", "appelle le", "compose Camille", "Appelle:Camille",
            "Appelle Camille 2", "Appelle Camille zéro", "Call my@email.example")
    }

    @Test fun ambiguousAndNegativeRecipientsNeverTurnIntoOtherCommands() {
        reject("N’appelle pas Camille", "Ne compose pas le 06 12 34 56 78", "Appelle pas Camille",
            "Appelle Camille ou Paul", "Appelle Camille puis raccroche", "Appelle Camille, Paul",
            "Appelle Camille; retour", "Call Camille and Paul", "Call John or Jane", "Call Bob instead",
            "Send a text to Camille or Paul", "Envoie un SMS à Camille et Paul", "SMS à Camille\nmessage salut",
            "Appelle les urgences", "Appelle SOS #", "Call emergency", "Appelle \u202eCamille")
    }

    @Test fun typedFrenchAndInternationalNumbersKeepTheirExplicitCountry() {
        for (number in listOf("0612345678", "06.12.34.56.78", "06 12-34 56 78", "06\u202f12 34 56 78")) {
            assertEquals("0612345678", normalizePhoneNumber(number))
            assertEquals("+33612345678", phoneNumberKey(number))
        }
        expect(Communication.Call("0612345678"), "compose le 06 12 34 56 78", "Appelle le numéro 0612345678.")
        expect(Communication.Call("+33612345678"), "Appelle +33 6 12 34 56 78", "compose le 0033 612345678")
        assertEquals("+12025550123", normalizePhoneNumber("+1 (202) 555-0123"))
        assertEquals("+442079460123", normalizePhoneNumber("00 44 20 7946 0123"))
        assertEquals("+351212345678", phoneNumberKey("+351 21 234 56 78"))
        assertEquals("+33612345678", phoneNumberKey("+33 6 12 34 56 78"))
    }

    @Test fun spokenNumbersSupportFrenchPairsOrIndividualDigits() {
        expect(Communication.Call("0612345678"),
            "Compose le zéro six douze trente-quatre cinquante-six soixante-dix-huit",
            "compose de zéro six douze trente-quatre cinquante-six soixante-dix-huit",
            "Composent le zéro six douze trente-quatre cinquante-six soixante-dix-huit",
            "appel zéro six douze trente quatre cinquante six soixante dix huit",
            "appelle zéro six un deux trois quatre cinq six sept huit",
            "Dial zero six one two three four five six seven eight")
        assertEquals("0121718099", normalizePhoneNumber("zéro un vingt et un soixante et onze quatre-vingts quatre-vingt-dix-neuf"))
        assertEquals("+33612345678", normalizePhoneNumber("plus trente trois six douze trente-quatre cinquante-six soixante-dix-huit"))
        assertEquals("+33612345678", normalizePhoneNumber("zéro zéro trente-trois six douze trente-quatre cinquante-six soixante-dix-huit"))
        assertEquals("+12025550123", normalizePhoneNumber("plus one two zero two five five five zero one two three"))
        assertNull(normalizePhoneNumber("zéro six douze trente quatre vingt un quatre-vingt-dix"))
        assertEquals("0612342190", normalizePhoneNumber("zéro six douze trente-quatre vingt-et-un quatre-vingt-dix"))
    }

    @Test fun shortNumbersCodesExtensionsAndUntrustedDialStringsAreRejected() {
        for (number in listOf("", "06", "112", "114", "15", "17", "18", "911", "999", "116117",
            "cent douze", "quinze", "dix huit", "neuf un un", "zéro six un deux trois quatre cinq six et huit",
            "1234567890", "061234567", "06123456789", "+33 06 12 34 56 78", "+330612345678",
            "+33 (0)6 12 34 56 78", "+33 6 12 34 56", "0000000000", "++33612345678", "+1234567890123456",
            "*#06#", "#31#0612345678", "*21*0612345678#", "06,12345678", "06;12345678",
            "0612345678 ext 45", "06123456p78", "06w12345678", "0612345678;postd=123",
            "tel:0612345678", "sms:0612345678", "sip:0612345678@example.org", "%2B33612345678",
            "06\u200b12345678", "06\u202e12345678", "06\t12345678", "06--12.34.56.78", "0".repeat(240))) {
            assertNull(number, normalizePhoneNumber(number))
            assertNull(number, parseCommunication("appelle $number"))
        }
    }

    @Test fun smsCanAskForTheMessageInASeparateTurn() {
        expect(Communication.Sms("camille", null), "Envoie un SMS à Camille", "envoie un s m s à Camille",
            "envoie un message à camille", "envoi d’un message à Camille", "envoie un texto à camille", "Message à Camille", "SMS a Camille", "teexto à camille",
            "send an SMS to Camille", "send a text to Camille", "Text Camille")
        expect(Communication.Sms("camille martin", null), "Envoyer un SMS à Camille Martin")
        expect(Communication.Sms("0612345678", null), "SMS au 06 12 34 56 78")
        reject("Envoie un SMS", "Envoie un SMS à", "SMS à message salut", "Text", "SMS à 112",
            "SMS à tel:0612345678", "SMS à Camille message", "SMS à Camille message :",
            "N’envoie pas de message à Camille", "envoie un service à Camille", "envoie un sommet à Papa")
    }

    @Test fun firstBodyMarkerEndsTheRecipientAndPreservesTheLiteralPayload() {
        expect(Communication.Sms("camille", "j'arrive"), "SMS à Camille message j'arrive",
            "Envoie un SMS à Camille pour lui dire que j'arrive", "envoie un message à camille pour lui dire que j'arrive")
        expect(Communication.Sms("camille martin", "À  14 h, n’oublie pas !"),
            "Envoie un s m s à Camille Martin message : À  14 h, n’oublie pas !")
        expect(Communication.Sms("camille", "Stop ; appelle Paul et envoie un message à Zoé."),
            "Envoie un SMS à Camille message Stop ; appelle Paul et envoie un message à Zoé.")
        expect(Communication.Sms("+12025550123", "I'm here!"), "Send an SMS to +1 (202) 555-0123 saying I'm here!")
        expect(Communication.Sms("camille", "First message, then call me."), "Text Camille message First message, then call me.")
    }
}
