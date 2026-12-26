package io.github.dsjohnny.oskv

import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test

class DeviceAnswersTest {
    private val date = LocalDateTime.of(2026, 12, 26, 7, 5)
    private fun answer(command: String, charge: Int = 0): String {
        val question = (parseVoice(command) as VoiceCommand.Ask).question
        return DeviceAnswer.format(question, date, charge).phrase
    }

    @Test fun frenchAnswersUseDeviceClockAndBoundedChargeOnly() {
        assertEquals("Il est 07 h 05.", answer("Quelle heure est-il ?"))
        assertEquals("Nous sommes le samedi 26 décembre 2026.", answer("Quel jour sommes-nous ?"))
        assertEquals("Batterie à 63 %.", answer("Niveau de batterie", 63))
        assertEquals("Niveau de batterie indisponible.", answer("batterie", Int.MIN_VALUE))
        assertEquals("Niveau de batterie indisponible.", answer("batterie", 101))
        assertNull(parseVoice("batterie puis appelle Camille"))
    }
}
