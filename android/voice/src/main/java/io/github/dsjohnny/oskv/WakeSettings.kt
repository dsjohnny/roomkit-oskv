package io.github.dsjohnny.oskv

import android.content.SharedPreferences
import java.text.Normalizer

/** A session takes one immutable snapshot. Command and review always stay on Vosk. */
internal class WakeSettings private constructor(
    val backend: String, val sensitivity: String, val customPhrase: String
) {
    val roomKit get() = backend == ROOMKIT
    val phrase get() = if (roomKit) customPhrase else DEFAULT_PHRASE
    val targets: List<String> get() = when {
        !roomKit -> emptyList()
        // The French phonemizer drops the final t of “kit”. Keep a spoken spelling too.
        phrase.equals(DEFAULT_PHRASE, ignoreCase = true) -> listOf(DEFAULT_PHRASE, "OK Roume quitte")
        else -> listOf(phrase)
    }

    fun useRoomKit(mode: LocalSpeech.Mode) = roomKit && mode == LocalSpeech.Mode.WAKE

    fun save(preferences: SharedPreferences) {
        preferences.edit().putString("wake_backend", backend)
            .putString("wake_sensitivity", sensitivity)
            .putString("wake_phrase", customPhrase).apply()
    }

    companion object {
        const val ROOMKIT = "roomkit"
        const val VOSK = "vosk"
        const val DEFAULT_PHRASE = "OK RoomKit"
        const val MAX_LENGTH = 48
        private const val DEFAULT_SENSITIVITY = "balanced"
        val sensitivities = listOf("cautious", DEFAULT_SENSITIVITY, "responsive")
        private val word = Regex("""[a-zA-ZÀ-ÖØ-öø-ÿŒœŸ]+(?:[-'’][a-zA-ZÀ-ÖØ-öø-ÿŒœŸ]+)*""")
        private val spaces = Regex("""\p{Zs}+""")

        // The native phonemizer applies the final minimum of five spoken sounds.
        fun create(backend: String, sensitivity: String, input: String): WakeSettings? {
            if (backend !in setOf(ROOMKIT, VOSK) || sensitivity !in sensitivities ||
                input.length > MAX_LENGTH || input.any(Char::isISOControl)
            ) return null
            val phrase = Normalizer.normalize(input, Normalizer.Form.NFC).replace(spaces, " ").trim(' ')
            val words = phrase.split(' ')
            if (words.size !in 2..6 || words.any { !word.matches(it) } ||
                phrase.count(Char::isLetter) < 5
            ) return null
            return WakeSettings(backend, sensitivity, phrase)
        }

        fun read(preferences: SharedPreferences): WakeSettings = create(
            preferences.getString("wake_backend", ROOMKIT).orEmpty(),
            preferences.getString("wake_sensitivity", DEFAULT_SENSITIVITY).orEmpty(),
            preferences.getString("wake_phrase", DEFAULT_PHRASE).orEmpty()
        ) ?: WakeSettings(ROOMKIT, DEFAULT_SENSITIVITY, DEFAULT_PHRASE)
    }
}
