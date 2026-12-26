package io.github.dsjohnny.oskv

/** A recipient is either a whole normalized favorite key or a validated dial string. */
sealed class Communication {
    data class Call(val recipient: String) : Communication() {
        override fun toString() = "Call(redacted)"
    }
    data class Sms(val recipient: String, val body: String?) : Communication() {
        override fun toString() = "Sms(redacted)"
    }
}

private val separator = Regex("""\p{Zs}""")
private val spaces = Regex("""\p{Zs}+""")
private val numeric = Regex("""[0-9]+""")
private val formatted = Regex("""\+? *(?:[0-9]+|\([0-9]{1,4}\))(?:[ .-]?(?:[0-9]++|\([0-9]{1,4}\)))*""")
private val spoken = Regex("""(?:\+ *|plus )?[a-zé0-9]+(?:[ -][a-zé0-9]+)*""", RegexOption.IGNORE_CASE)
private val frenchPrefix = Regex("""^(?:\+ *|plus |00 |zero zero )trente[ -]trois """)
private val spokenNumbers = buildMap {
    val small = ("zero un deux trois quatre cinq six sept huit neuf dix onze douze treize " +
        "quatorze quinze seize").split(' ') + listOf("dix sept", "dix huit", "dix neuf")
    small.forEachIndexed { index, word -> put(word, index.toString()) }
    "zero one two three four five six seven eight nine".split(' ').forEachIndexed { index, word ->
        put(word, index.toString())
    }
    for ((base, ten) in listOf(
        20 to "vingt", 30 to "trente", 40 to "quarante", 50 to "cinquante",
        60 to "soixante", 80 to "quatre vingt"
    )) {
        put(ten, base.toString())
        for (unit in 1..if (base >= 60) 19 else 9) {
            val value = (base + unit).toString()
            put("$ten ${small[unit]}", value)
            if (unit % 10 == 1 && base != 80) put("$ten et ${small[unit]}", value)
        }
    }
    put("quatre vingts", "80")
}

/** Structural checks only. Never infer a country, add missing digits or accept a short code. */
private fun canonicalNumber(digits: String): String? {
    if (digits.startsWith('0') && !digits.startsWith("00")) return digits.takeIf { it.length == 10 }
    val international = when {
        digits.startsWith('+') -> digits.drop(1)
        digits.startsWith("00") -> digits.drop(2)
        else -> return null
    }
    if (international.length !in 8..15 || international.first() == '0') return null
    if (international.startsWith("33") && (international.length != 11 || international[2] == '0')) return null
    if (international.startsWith('1') && (international.length != 11 || international[1] < '2')) return null
    return "+$international"
}

fun normalizePhoneNumber(raw: String): String? {
    if (raw.length !in 1..240 || raw.any(Char::isISOControl)) return null
    val text = raw.trim().replace(spaces, " ")
    if (formatted.matches(text)) {
        return canonicalNumber(text.filter { it == '+' || it in '0'..'9' })
    }
    if (!spoken.matches(text)) return null
    val words = text.lowercase().replace('é', 'e').replaceFirst(frenchPrefix, "+33 ")
    val plus = words.startsWith('+') || words.startsWith("plus ")
    val tokens = (if (words.startsWith('+')) words.drop(1) else words.removePrefix("plus ")).trimStart().split(' ')
    if (tokens.size > 32) return null

    // Spaced French pairs can overlap ("trente quatre vingt un"). Consider every
    // valid segmentation. A hyphenated compound must stay together. Fail on ambiguity.
    val candidates = mutableSetOf<String>()
    var budget = 1024
    fun visit(index: Int, prefix: String) {
        if (--budget < 0 || candidates.size > 1 || prefix.length > 17) return
        if (index == tokens.size) {
            canonicalNumber(prefix)?.let(candidates::add)
            return
        }
        val token = tokens[index]
        if (numeric.matches(token)) {
            visit(index + 1, prefix + token)
            return
        }
        for (end in index + 1..minOf(tokens.size, index + 4)) {
            val number = tokens.subList(index, end).joinToString(" ").replace('-', ' ')
            val digits = spokenNumbers[number] ?: continue
            visit(end, prefix + digits)
        }
    }
    visit(0, if (plus) "+" else "")
    return candidates.singleOrNull()?.takeIf { budget >= 0 }
}

/** Compare a French local entry with the corresponding +33 international entry. */
fun phoneNumberKey(raw: String): String? = normalizePhoneNumber(raw)?.let {
    if (it.startsWith("0")) "+33" + it.drop(1) else it
}

private val name = Regex("""\p{L}[\p{L}\p{M}]*+(?:['’ -]\p{L}[\p{L}\p{M}]*+)*""")
private val reserved = ("et ou puis ensuite sinon pas ne non jamais plutot sauf arrête stop annule " +
    "appelle appeler appel compose envoie envoyer raccroche message sms texto dire pour que " +
    "and or then instead not never cancel call dial text send saying plus pause extension poste " +
    "urgence urgences emergency tel telephone phone mobile numéro").split(' ').mapTo(mutableSetOf(), ::normalizeVoice) +
    spokenNumbers.keys.flatMap { it.split(' ') } + setOf("cent", "cents", "mille", "double", "triple", "oh")

fun communicationAlias(raw: String): String? {
    if (raw.length !in 1..96 || raw.any(Char::isISOControl)) return null
    val value = raw.trim().replace(spaces, " ")
    if (!name.matches(value)) return null
    val key = normalizeVoice(value)
    if (key in setOf("le", "la", "au", "a", "to", "the", "un", "une", "s m s")) return null
    return key.takeIf { it.isNotBlank() && it.split(' ').none(reserved::contains) }
}

private val callPrefix = Regex("""(?i)^(appelle|appel|appeler|appelez|compose|composez|composer|composent|call|dial) +""")
private val numberPrefix = Regex("""(?i)^(?:le num[eé]ro|num[eé]ro|le|au|the number|number) +""")
private const val SMS = """s *m *s"""
// Vosk can render "texto" as "teexto". Keep this variant confined to the command prefix.
private const val SEND_FR = """(?:(?:envoie|envoi|envoyer|envoyez) +un|envoi +d[’']un) +"""
private val smsPrefix = Regex(
    """(?i)^(?:(?:$SEND_FR)?(?:$SMS|teexto|texto|message) +(?:[aà]|au) +""" +
        """|(?:send +(?:an? +)?)?(?:$SMS|text|message) +to +|text +)"""
)
private val messageMarker = Regex("""(?i) +(?:message|pour +lui +dire +que|saying)(?: *: *| +|$)""")

private fun recipient(raw: String, dialOnly: Boolean): String? {
    val value = raw.trim().trimEnd('.', '!', '?').trimEnd()
    val number = normalizePhoneNumber(value.replaceFirst(numberPrefix, ""))
    return number ?: if (dialOnly) null else communicationAlias(value)
}

/** The first explicit message marker ends the address. The body stays literal, including commands. */
fun parseCommunication(raw: String): Communication? {
    if (raw.length !in 1..4096 || raw.any { it.isISOControl() || it in '\u2028'..'\u202e' || it in '\u2066'..'\u2069' }) {
        return null
    }
    val original = raw.trim()
    // Replace each separator one-for-one so indices still point into the unmodified body.
    val text = original.replace(separator, " ")
    callPrefix.find(text)?.let {
        val dial = it.groupValues[1].startsWith("compos", true) || it.groupValues[1].equals("dial", true)
        val target = text.drop(it.value.length)
        // The French recognizer sometimes hears "compose de" for "compose le".
        val address = recipient(if (dial) target.removePrefix("de ") else target, dial) ?: return null
        return Communication.Call(address)
    }
    val start = smsPrefix.find(text)?.value?.length ?: return null
    val marker = messageMarker.find(text, start)
    val address = recipient(text.substring(start, marker?.range?.first ?: text.length), false) ?: return null
    val body = marker?.let { original.substring(it.range.last + 1).trim().ifEmpty { return null } }
    return Communication.Sms(address, body)
}
