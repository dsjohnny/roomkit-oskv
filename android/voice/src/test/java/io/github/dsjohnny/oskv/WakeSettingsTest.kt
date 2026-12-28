package io.github.dsjohnny.oskv

import io.github.dsjohnny.oskv.LocalSpeech.Mode
import org.junit.Assert.*
import org.junit.Test

class WakeSettingsTest {
    @Test fun roomKitOnlyReceivesStandbyAudio() {
        val settings = requireNotNull(WakeSettings.create("roomkit", "balanced", "OK RoomKit"))
        assertEquals(listOf("OK RoomKit", "OK Roume quitte"), settings.targets)
        assertEquals(listOf(Mode.WAKE), Mode.entries.filter(settings::useRoomKit))
    }

    @Test fun legacySelectionKeepsTheCustomPhraseForLaterOnly() {
        val settings = requireNotNull(WakeSettings.create("vosk", "responsive", "Salut Marcel"))
        assertEquals("OK RoomKit", settings.phrase)
        assertEquals("Salut Marcel", settings.customPhrase)
        assertTrue(settings.targets.isEmpty())
        assertFalse(Mode.entries.any(settings::useRoomKit))
    }

    @Test fun customPhraseReplacesTheDefaultAndIsNormalized() {
        for (sensitivity in listOf("cautious", "balanced", "responsive")) {
            val settings = requireNotNull(WakeSettings.create("roomkit", sensitivity, "  Salut   Rene\u0301  "))
            assertEquals(sensitivity, settings.sensitivity)
            assertEquals("Salut René", settings.phrase)
            assertEquals(listOf("Salut René"), settings.targets)
        }
        assertNotNull(WakeSettings.create("roomkit", "balanced", "Hé Jean-Luc"))
        assertNotNull(WakeSettings.create("roomkit", "balanced", "Bonjour l’ami"))
    }

    @Test fun malformedSettingsNeverGetPassedToNativeCode() {
        for (phrase in listOf("", "Bonjour", "oh ah", "salut\nmarcel", "Salut\u202e Marcel",
            "A B C D E F G", "OK " + "x".repeat(46), "OK 123", "Salut, Marcel", "OK--- Marie",
            "Salut Marcel/Bonjour", "OK || Marc", "Hey [unk]", "Salut \u0000Marcel")) {
            assertNull(WakeSettings.create("roomkit", "balanced", phrase))
        }
        assertNull(WakeSettings.create("unknown", "balanced", "Salut Marcel"))
        assertNull(WakeSettings.create("roomkit", "unknown", "Salut Marcel"))
    }
}
