package io.github.dsjohnny.oskv

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import java.text.Normalizer
import java.util.Locale

sealed class DailyRequest {
    data class Timer(val seconds: Int) : DailyRequest()
    data class Alarm(val hour: Int, val minute: Int) : DailyRequest()
    data class Route(val destination: String) : DailyRequest()
}

private val route = Regex(
    """(?i)(?:itin[eé]raire (?:vers|pour|[aà])|(?:emm[eè]ne[z]?|am[eè]ne)[ -]moi (?:[aà]|au|aux|vers)|""" +
        """directions to|route to|take me to|navigate to) (.+)"""
)
private val place = Regex("""[\p{L}\p{M}\p{N}][\p{L}\p{M}\p{N} ’'.,()\-]{0,159}""")
private val chained = Regex("""\b(?:puis|ensuite|then|ou bien|and then|et ouvre|and open)\b""")

private fun validPlace(destination: String): Boolean =
    place.matches(destination) && destination.any { it.isLetter() } &&
        !chained.containsMatchIn(normalizeVoice(destination))

private val timer = Regex(
    """(?:(?:mets|met|mais|lance|demarre|regle) (?:un |le )?)?minuteur (?:de |d |pour )?(.+)""" +
        """|(?:(?:set|start) (?:a )?)?timer (?:for )?(.+)"""
)
private val alarm = Regex(
    """(?:(?:reveille|reveil) moi|(?:(?:mets|met|mais|regle) (?:un |une |le |l )?)?(?:reveil|alarme)) (?:a |pour )?(.+)""" +
        """|(?:(?:set (?:an )?)?alarm|wake me up) (?:at |for )?(.+)"""
)
private val space = Regex("""[\p{Z} ]+""")
private val clockText = Regex("""[\p{L}\p{M}0-9 :’'\-]+""")
private val compoundWord = Regex("""(?<=\p{L})-(?=\p{L})""")
private val attachedUnit = Regex("""(?<=[0-9])(?=(?:h|s|min|am|pm)\b)""")
private val digital = Regex("""([0-9]{1,2}) *[:h] *([0-9]{2})""")
private val digits = Regex("""[0-9]{1,5}""")

// Closed vocabulary for French and English number words. Do not infer missing units or dates.
private val numbers = buildMap {
    val fr = ("zero un deux trois quatre cinq six sept huit neuf dix onze douze treize " +
        "quatorze quinze seize").split(' ') + listOf("dix sept", "dix huit", "dix neuf")
    val en = ("zero one two three four five six seven eight nine ten eleven twelve thirteen " +
        "fourteen fifteen sixteen seventeen eighteen nineteen").split(' ')
    put("une", 1)
    for (i in 0..19) {
        put(fr[i], i)
        put(en[i], i)
    }
    val french = listOf("vingt", "trente", "quarante", "cinquante", "soixante", "quatre vingt")
    val english = listOf("twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
    for (i in 20..99) {
        val base = when (i / 10) {
            7 -> 60
            9 -> 80
            else -> i / 10 * 10
        }
        val tens = if (base == 80) french.last() else french[base / 10 - 2]
        val unit = i - base
        val link = if (unit == 1 && base < 80 || i == 71) " et " else " "
        put(if (unit == 0) tens else tens + link + fr[unit], i)
        if (unit == 1) put(tens + link + "une", i)
        val ten = english[i / 10 - 2]
        put(if (i % 10 == 0) ten else ten + " " + en[i % 10], i)
    }
    put("quatre vingts", 80)
}

private fun number(text: String): Int? = numbers[text] ?: text.takeIf(digits::matches)?.toIntOrNull()

private fun duration(text: String): DailyRequest.Timer? {
    val words = text.split(' ')
    var start = 0
    var seconds = 0
    var previous = 3601
    for ((i, word) in words.withIndex()) {
        val factor = when (word) {
            "h", "heure", "heures", "hour", "hours" -> 3600
            "min", "minute", "minutes" -> 60
            "s", "seconde", "secondes", "second", "seconds" -> 1
            else -> continue
        }
        if (factor >= previous) return null
        if (start > 0 && words[start] in setOf("et", "and")) start++
        val value = number(words.subList(start, i).joinToString(" ")) ?: return null
        if (value <= 0 || (start > 0 && value >= 60)) return null
        seconds += value * factor
        if (seconds > 86_400) return null
        previous = factor
        start = i + 1
    }
    return if (start == words.size && seconds > 0) DailyRequest.Timer(seconds) else null
}

private fun minutes(text: String): Int? = when (text) {
    "" -> 0
    "et quart", "et un quart" -> 15
    "et demie", "et demi" -> 30
    else -> number(text.removeSuffix(" minutes").removeSuffix(" minute")
        .removePrefix("zero ").removePrefix("oh "))
}

private fun timeOfDay(text: String, english: Boolean): DailyRequest.Alarm? {
    val meridiem = text.substringAfterLast(' ').takeIf { it == "am" || it == "pm" }
    val value = if (meridiem != null) text.substringBeforeLast(' ') else text
    val clock = digital.matchEntire(value)
    val words = value.split(' ')
    val marker = words.indexOfFirst { it in setOf("h", "heure", "heures") }
    val (hour, minute) = when {
        clock != null -> clock.groupValues[1].toInt() to clock.groupValues[2].toInt()
        value in setOf("midi", "noon") && meridiem == null -> 12 to 0
        value in setOf("minuit", "midnight") && meridiem == null -> 0 to 0
        marker >= 0 -> number(words.take(marker).joinToString(" ")) to
            minutes(words.drop(marker + 1).joinToString(" "))
        number(value) != null -> number(value) to 0
        english -> {
            val split = (1 until words.size).mapNotNull { i ->
                val h = number(words.take(i).joinToString(" ")) ?: return@mapNotNull null
                val m = minutes(words.drop(i).joinToString(" ")) ?: return@mapNotNull null
                if (h in 0..23 && m in 0..59) h to m else null
            }
            split.singleOrNull() ?: return null
        }
        else -> return null
    }
    if (hour == null || hour !in 0..23 || minute == null || minute !in 0..59) return null
    if (meridiem != null && hour !in 1..12) return null
    return DailyRequest.Alarm(when (meridiem) {
        "am" -> hour % 12
        "pm" -> hour % 12 + 12
        else -> hour
    }, minute)
}

/** A complete utterance only. Keep the destination intact, including accents and house numbers. */
fun parseDaily(raw: String): DailyRequest? {
    if (!validDisplayText(raw)) return null
    val text = Normalizer.normalize(raw.trim(), Normalizer.Form.NFC)
        .replace(space, " ").trimEnd('.', '!', '?').trimEnd()
    route.matchEntire(text)?.let {
        val destination = it.groupValues[1]
        return if (validPlace(destination)) DailyRequest.Route(destination) else null
    }
    if (!clockText.matches(text)) return null
    val value = text.replace(compoundWord, " ")
    if ('-' in value) return null
    val key = value.split(':').joinToString(":") { normalizeVoice(it) }.replace(attachedUnit, " ")
    timer.matchEntire(key)?.let { return duration(it.groupValues[1].ifBlank { it.groupValues[2] }) }
    alarm.matchEntire(key)?.let {
        val english = it.groupValues[2].isNotEmpty()
        return timeOfDay(it.groupValues[if (english) 2 else 1], english)
    }
    return null
}

/** Prepare an action without starting an activity until the separate OSKV approval. */
object DailyActions {
    private const val MAPS = "com.google.android.apps.maps"

    @Suppress("DEPRECATION")
    fun prepare(context: Context, request: DailyRequest): ScreenResult {
        val failure = ScreenResult.Failure(context.getString(
            if (request is DailyRequest.Route) R.string.daily_maps_missing else R.string.daily_clock_missing
        ))
        val label: String
        val intent: Intent
        when (request) {
            is DailyRequest.Timer -> {
                val seconds = request.seconds
                if (seconds !in 1..86_400) return failure
                label = String.format(Locale.ROOT, "%02d h %02d min %02d s",
                    seconds / 3600, seconds / 60 % 60, seconds % 60)
                intent = Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            }
            is DailyRequest.Alarm -> {
                if (request.hour !in 0..23 || request.minute !in 0..59) return failure
                label = String.format(Locale.ROOT, "%02d:%02d", request.hour, request.minute)
                intent = Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, request.hour)
                    .putExtra(AlarmClock.EXTRA_MINUTES, request.minute)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            }
            is DailyRequest.Route -> {
                if (!validPlace(request.destination)) return failure
                label = request.destination
                val address = Uri.Builder().scheme("https").authority("www.google.com")
                    .appendPath("maps").appendPath("dir").appendPath("")
                    .appendQueryParameter("api", "1")
                    .appendQueryParameter("destination", request.destination).build()
                intent = Intent(Intent.ACTION_VIEW, address).addCategory(Intent.CATEGORY_BROWSABLE)
                    .setPackage(MAPS)
            }
        }
        fun target(): ComponentName? {
            val info = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo ?: return null
            if (!info.enabled || !info.exported || info.packageName == "android") return null
            if (request is DailyRequest.Route && info.packageName != MAPS) return null
            return ComponentName(info.packageName, info.name)
        }
        val selected = target() ?: return failure
        return ScreenResult.Ready(selected.packageName, label) {
            target() == selected && Launcher.start(context, Intent(intent).setComponent(selected))
        }
    }
}
