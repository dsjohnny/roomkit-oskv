package io.github.dsjohnny.oskv

import org.junit.Assert.*
import org.junit.Test
import javax.crypto.KeyGenerator

class VoiceContactsTest {
    private val first = VoiceContact("Élodie-Marie", "0199000001")
    private val second = VoiceContact("Camille", "+33199000002")

    @Test fun lookupRequiresOneCompleteSpokenName() {
        val entries = listOf(first, second)
        assertEquals(first, ContactBook.lookup(entries, "elodie marie"))
        assertNull(ContactBook.lookup(entries, "Élodie"))
        assertNull(ContactBook.lookup(entries, "Camille ou Élodie"))
        assertNull(ContactBook.lookup(entries + first, "Élodie Marie"))
        assertFalse(first.directCall)
        assertFalse(first.toString().contains(first.number))
        assertFalse(first.toString().contains(first.alias))
    }

    @Test fun noSilentRepairsOrTruncationInTheEditor() {
        assertEquals("0199000001", ContactBook.number("01 99.00-00 01"))
        assertEquals("+33199000001", ContactBook.number("+33 1 99 00 00 01"))
        for (number in listOf(
            "01 99 00 00 01#", "0199000001;3", "0199000001,45", "0199000001\n",
            "0199000001 / 0199000002", "*0199000001", "０１９９０００００１", "(01) 99 00 00 01",
            "01 99 00 00 01 poste 5", "01990000010", "zéro un neuf neuf zéro zéro zéro zéro zéro un"
        )) assertNull(number, ContactBook.number(number))
        for (name in listOf("Marie ou Paul", "12", "Camille\u202e", "Alex\n", "Stop", "A".repeat(49))) {
            assertNull(name, ContactBook.alias(name))
        }
        assertEquals("Anne-Marie", ContactBook.alias("Anne-Marie"))
    }

    @Test fun insertAndEditRejectAliasAndNumberCollisions() {
        val entries = listOf(first, second)
        assertNull(ContactBook.replace(entries, null, VoiceContact("elodie marie", "0199000003")))
        assertNull(ContactBook.replace(entries, null, VoiceContact("Lucas", "+33199000001")))
        assertNull(ContactBook.replace(entries, first, first.copy(number = "0199000002")))
        assertNull(ContactBook.replace(entries, second, second.copy(alias = "Élodie Marie")))
        assertNull(ContactBook.replace(entries, null, first.copy(alias = "Autre", number = "01 99 00 00 03")))
    }

    @Test fun editsAndDeletionHonorTheOriginalSnapshot() {
        val optedIn = first.copy(directCall = true)
        val current = listOf(first, second)
        val updated = requireNotNull(ContactBook.replace(current, first, optedIn))
        assertEquals(optedIn, ContactBook.lookup(updated, first.alias))
        assertNull(ContactBook.replace(updated, first, null))
        assertNull(ContactBook.replace(updated, first, first.copy(alias = "Lina")))
        assertEquals(listOf(second), ContactBook.replace(updated, optedIn, null))
    }

    @Test fun encryptedBookRoundTripsWithOptInsAndRejectsUnreadableData() {
        val generator = KeyGenerator.getInstance("AES").apply { init(256) }
        val key = generator.generateKey()
        val entries = listOf(first, second.copy(directCall = true))
        val encrypted = ContactBook.seal(entries, key)
        assertEquals(entries, ContactBook.open(encrypted, key))
        assertFalse(encrypted.contentEquals(ContactBook.seal(entries, key)))
        assertTrue(ContactBook.open(ContactBook.seal(emptyList(), key), key).isEmpty())
        assertTrue(runCatching { ContactBook.open(encrypted.dropLast(1).toByteArray(), key) }.isFailure)
        assertTrue(runCatching { ContactBook.open(encrypted, generator.generateKey()) }.isFailure)
    }
}
