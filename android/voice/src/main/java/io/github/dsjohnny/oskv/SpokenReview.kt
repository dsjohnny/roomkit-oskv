package io.github.dsjohnny.oskv

/** Only a fresh, separate utterance may decide the single displayed proposal. */
internal class SpokenReview(
    private val request: Long,
    val kind: Kind,
    private val started: Long
) {
    enum class Kind { ORDINARY, EXPLICIT, TOUCH }
    enum class Decision { ACCEPT, CANCEL, STOP, EXPIRED, REPEAT }
    private var consumed = false

    fun answer(id: Long, text: String, now: Long): Decision {
        if (consumed || id != request || now - started !in 0L until ANSWER_MS) return Decision.EXPIRED
        val key = normalizeVoice(text)
        val decision = when {
            key in setOf("stop", "arrete", "arreter", "arrete tout", "coupe le micro") -> Decision.STOP
            key in setOf("non", "annule", "annuler", "non annule", "refuse") -> Decision.CANCEL
            kind == Kind.TOUCH -> Decision.REPEAT
            key in setOf("je confirme", "oui je confirme") -> Decision.ACCEPT
            kind == Kind.ORDINARY && key == "oui" -> Decision.ACCEPT
            else -> Decision.REPEAT
        }
        if (decision != Decision.REPEAT) consumed = true
        return decision
    }

    companion object {
        const val ANSWER_MS = 15_000L
        const val FOLLOW_UP_MS = 15_000L
        fun kindFor(command: VoiceCommand): Kind = when (command) {
            is VoiceCommand.Search, is VoiceCommand.Communicate, is VoiceCommand.Daily -> Kind.EXPLICIT
            is VoiceCommand.Tap, is VoiceCommand.Dictate, is VoiceCommand.Ask, VoiceCommand.Help, VoiceCommand.Stop -> Kind.TOUCH
            is VoiceCommand.Open, is VoiceCommand.Media, is VoiceCommand.Scroll,
            VoiceCommand.Home, VoiceCommand.Back, VoiceCommand.Recents -> Kind.ORDINARY
        }
    }
}
