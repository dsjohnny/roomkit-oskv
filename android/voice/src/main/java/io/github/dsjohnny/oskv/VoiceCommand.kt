package io.github.dsjohnny.oskv

import java.text.Normalizer
import java.util.Locale

/** A single request. App names and labels are lookup keys, never partial matches. */
sealed class VoiceCommand {
    data class Open(val app: String) : VoiceCommand()
    data class Tap(val label: String, val ordinal: Int? = null) : VoiceCommand()
    data class Scroll(val down: Boolean) : VoiceCommand()
    data class Dictate(val text: String) : VoiceCommand()
    data class Search(val query: String, val youtube: Boolean = false) : VoiceCommand()
    data class Communicate(val request: Communication) : VoiceCommand()
    data class Daily(val request: DailyRequest) : VoiceCommand()
    data class Ask(val question: DeviceQuestion) : VoiceCommand()
    data class Media(val action: MediaAction) : VoiceCommand()
    data object Home : VoiceCommand()
    data object Back : VoiceCommand()
    data object Recents : VoiceCommand()
    data object Stop : VoiceCommand()
    data object Help : VoiceCommand()
}

private val marks = Regex("""\p{M}+""")
private val separators = Regex("""[^\p{L}\p{N}]+""")

/** Use the same key for the spoken target and the displayed name. */
fun normalizeVoice(text: String): String {
    val lower = text.lowercase(Locale.ROOT).replace("œ", "oe").replace("æ", "ae")
    val folded = Normalizer.normalize(lower, Normalizer.Form.NFD).replace(marks, "")
    return folded.replace(separators, " ").trim()
}

// Union of the "stop" lists in desktop/i18n/{fr,en}.controls.json.
private val stops = setOf(
    "stop", "arrête", "arrêtes", "arrêtez", "arrêter", "arrêt", "annule", "annulez",
    "annuler", "interromps", "pause", "cancel"
).mapTo(mutableSetOf(), ::normalizeVoice)

private val verbAndText = Regex("""([\p{L}\p{M}]+)(?:[\s\p{Z}]*[:,]|[\s\p{Z}]+)(.+)""")
private val searchFor = Regex("""(?i)^for(?:[\s\p{Z}]+|$)""")
private val youtubePrefix = Regex(
    """(?i)^(?:(?:sur|on)[\s\p{Z}]+)?you[\s\p{Z}]*tube(?:[\s\p{Z}:,]+|$)"""
)
private val youtubeSuffix = Regex("""(?i)[\s\p{Z}]+(?:sur|on)[\s\p{Z}]+you[\s\p{Z}]*tube[.?!]*$""")
private val article = Regex("""^(?:le|la|les|l|the)(?: |$)""")
private val open = Regex("""(?:ouvre|ouvrir|ouvrons|lance|lancer|open|launch) (.+)""")
private val tap = Regex("""(?:appuie sur|appui sur|appuyer sur|touche|clique sur|clic sur|tap|click|press) (.+)""")
private val ambiguous = Regex(
    """(?:^| )(?:pas|jamais|not|never|et|ou|puis|ensuite|and|or|then|plutot|instead)(?: |$)"""
)

/** Parse a final transcript. Never split a request or interpret dictated text as a command. */
fun parseVoice(text: String): VoiceCommand? {
    val raw = text.trim()
    if (raw.isEmpty() || raw.length > 4096 || raw.any { it == '\n' || it == '\r' }) return null
    val key = normalizeVoice(raw)
    when (key) {
        "" -> return null
        in stops, "arrete toi", "stop maintenant", "stop now" -> return VoiceCommand.Stop
        "aide", "commandes", "aide vocale", "help", "commands" -> return VoiceCommand.Help
        "accueil", "ecran d accueil", "retour a l accueil", "home", "go home", "home screen" ->
            return VoiceCommand.Home
        "retour", "reviens", "retour en arriere", "back", "go back" -> return VoiceCommand.Back
        "applications recentes", "application recente", "applis recentes", "appli recente",
        "recents", "recent apps", "show recent apps" -> return VoiceCommand.Recents
        "descends", "descend", "descendre", "defile vers le bas", "fais defiler vers le bas", "scroll down" ->
            return VoiceCommand.Scroll(down = true)
        "remonte", "remonter", "monte", "defile vers le haut", "fais defiler vers le haut", "scroll up" ->
            return VoiceCommand.Scroll(down = false)
        "monte le volume", "montez le volume", "monte le son", "augmente le volume", "augmente le son",
        "volume up", "turn up the volume" -> return VoiceCommand.Media(MediaAction.VOLUME_UP)
        "baisse le volume", "baissez le volume", "baisse le son", "diminue le volume", "diminue le son",
        "volume down", "turn down the volume" -> return VoiceCommand.Media(MediaAction.VOLUME_DOWN)
        "mets la video en pause", "met la video en pause", "mais la video en pause",
        "mets la musique en pause", "met la musique en pause", "mais la musique en pause",
        "mets en pause", "met en pause", "mais en pause",
        "pause la lecture", "pause media", "pause playback", "pause the video" ->
            return VoiceCommand.Media(MediaAction.PAUSE)
        "reprends la lecture", "reprend la lecture", "reprendre la lecture", "reprends la video",
        "reprends la musique", "resume playback", "resume media", "resume the video" ->
            return VoiceCommand.Media(MediaAction.RESUME)
    }

    // Extract the payload from the original string, not from the accent-folded key.
    verbAndText.matchEntire(raw)?.let { match ->
        val payload = match.groupValues[2].trim()
        when (val verb = normalizeVoice(match.groupValues[1])) {
            "ecris", "ecrit", "ecrire", "dicte", "saisis", "type", "write", "dictate" ->
                return payload.takeIf { normalizeVoice(it).isNotEmpty() }?.let(VoiceCommand::Dictate)
            "recherche", "cherche", "search" -> {
                val terms = if (verb == "search") payload.replaceFirst(searchFor, "") else payload
                val prefix = youtubePrefix.find(terms)
                val suffix = youtubeSuffix.find(terms)
                val query = when {
                    prefix != null -> {
                        val rest = terms.drop(prefix.value.length)
                        if (verb == "search") rest.replaceFirst(searchFor, "") else rest
                    }
                    suffix != null -> terms.take(suffix.range.first)
                    else -> terms
                }.trim()
                if (normalizeVoice(query).isEmpty()) return null
                return VoiceCommand.Search(query, youtube = prefix != null || suffix != null)
            }
        }
    }

    parseCommunication(raw)?.let { return VoiceCommand.Communicate(it) }
    parseDaily(raw)?.let { return VoiceCommand.Daily(it) }
    deviceQuestion(key)?.let { return VoiceCommand.Ask(it) }
    if (ambiguous.containsMatchIn(key) || raw.any { it in ";&|" }) return null
    open.matchEntire(key)?.let { match ->
        val app = match.groupValues[1].replaceFirst(article, "")
        return app.takeIf { it.isNotEmpty() }?.let(VoiceCommand::Open)
    }
    tap.matchEntire(key)?.let { match ->
        val label = match.groupValues[1].removePrefix("on ")
        when (label) {
            "le premier bouton", "le 1er bouton", "the first button", "first button" ->
                return VoiceCommand.Tap("", ordinal = 1)
            "le deuxieme bouton", "le second bouton", "le 2e bouton", "the second button", "second button" ->
                return VoiceCommand.Tap("", ordinal = 2)
        }
        return label.takeUnless { it == "on" }?.let(VoiceCommand::Tap)
    }
    return null
}
