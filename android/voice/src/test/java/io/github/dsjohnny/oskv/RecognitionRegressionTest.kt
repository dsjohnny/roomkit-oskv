package io.github.dsjohnny.oskv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Replay the fixed synthetic transcripts in voice/benchmark. No microphone or app launches. */
class RecognitionRegressionTest {
    @Test fun replayBothFrenchVoices() {
        val transcripts = listOf(
            "ouvre la calculatrice" to VoiceCommand.Open("calculatrice"),
            "écran d'accueil" to VoiceCommand.Home,
            "ouvre les paramètres" to VoiceCommand.Open("parametres"),
            "retour" to VoiceCommand.Back,
            "application récente" to VoiceCommand.Recents,
            "descends" to VoiceCommand.Scroll(true),
            "remonte" to VoiceCommand.Scroll(false),
            "ouvre youtube" to VoiceCommand.Open("youtube"),
            "ouvre l'horloge" to VoiceCommand.Open("horloge"),
            "écrit bonjour" to VoiceCommand.Dictate("bonjour"),
            "appuie sur détails" to VoiceCommand.Tap("details"),
            "accueil" to VoiceCommand.Home,
            "recherche sur youtube jazz" to VoiceCommand.Search("jazz", youtube = true),
            "stop" to VoiceCommand.Stop
        )
        // Tom produced the list above. SIWIS produced two additional variants.
        val secondVoice = mapOf("ouvre youtube" to "ouvrons youtube", "ouvre l'horloge" to "ouvrent leur langue")
        var accepted = 0
        for ((text, expected) in transcripts) {
            assertEquals(text, expected, parseVoice(text))
            accepted++
            val variant = secondVoice[text] ?: text
            if (variant == "ouvrent leur langue") {
                // Refuse the unknown transcript instead of inferring an unrelated application.
                assertNull(parseVoice(variant))
            } else {
                assertEquals(variant, expected, parseVoice(variant))
                accepted++
            }
        }
        assertEquals(27, accepted)
    }
}
