package io.github.dsjohnny.oskv

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

internal data class LaunchTarget(val key: String, val label: String, val app: String, val activity: String)

internal object Launcher {
    private val aliases = mapOf(
        "com.sec.android.app.popupcalculator" to listOf("calculatrice", "calculette", "calculator"),
        "com.google.android.calculator" to listOf("calculatrice", "calculette", "calculator"),
        "com.android.calculator2" to listOf("calculatrice", "calculette", "calculator"),
        "com.sec.android.app.camera" to listOf("camera", "appareil photo", "photo"),
        "com.samsung.android.app.notes" to listOf("notes", "samsung notes"),
        "com.sec.android.app.clockpackage" to listOf("horloge", "clock"),
        "com.google.android.youtube" to listOf("youtube", "you tube"),
        "com.google.android.apps.maps" to listOf("maps", "google maps", "cartes"),
        "com.android.chrome" to listOf("chrome", "google chrome"),
        "com.whatsapp" to listOf("whatsapp", "whats app"),
        "com.sec.android.gallery3d" to listOf("galerie", "gallery"),
        "com.sec.android.app.myfiles" to listOf("mes fichiers", "my files"),
        "com.samsung.android.calendar" to listOf("calendrier", "agenda", "calendar")
    )

    fun resolve(key: String, list: List<LaunchTarget>): List<LaunchTarget> {
        val name = normalizeVoice(key)
        if (name.isBlank()) return emptyList()
        val exact = list.filter { it.key == name }
        return exact.ifEmpty { list.filter { name in aliases[it.app].orEmpty() } }
            .distinctBy { it.app to it.activity }
    }

    @Suppress("DEPRECATION")
    private fun installed(context: Context): List<LaunchTarget> {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val manager = context.packageManager
        return manager.queryIntentActivities(query, 0).mapNotNull { item ->
            val info = item.activityInfo
            if (!info.enabled || !info.exported || info.packageName == context.packageName) {
                return@mapNotNull null
            }
            val label = item.loadLabel(manager).toString().trim()
            if (!validDisplayText(label) || label.length > 120) return@mapNotNull null
            LaunchTarget(normalizeVoice(label), label, info.packageName, info.name)
        }
    }

    fun prepare(context: Context, key: String): ScreenResult {
        if (key in setOf("parametres", "reglages", "settings", "parametres du telephone")) {
            return ScreenResult.Ready("", context.getString(R.string.control_settings)) {
                start(context, Intent(Settings.ACTION_SETTINGS))
            }
        }
        val candidates = resolve(key, installed(context))
        val selected = candidates.singleOrNull() ?: return ScreenResult.Failure(
            context.getString(if (candidates.isEmpty()) R.string.control_missing else R.string.control_ambiguous)
        )
        return ScreenResult.Ready(selected.app, selected.label) {
            val current = resolve(key, installed(context)).singleOrNull()
            current == selected && start(context, Intent.makeMainActivity(
                ComponentName(selected.app, selected.activity)
            ).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK })
        }
    }

    fun search(context: Context, query: String): ScreenResult {
        val address = Uri.Builder().scheme("https").authority("www.google.com")
            .appendPath("search").appendQueryParameter("q", query).build()
        return ScreenResult.Ready("www.google.com", query) {
            start(context, Intent(Intent.ACTION_VIEW, address).addCategory(Intent.CATEGORY_BROWSABLE))
        }
    }

    fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: RuntimeException) {
        false
    }
}

internal fun validDisplayText(text: String): Boolean =
    text.isNotBlank() && text.length <= 512 && text.none {
        it.isISOControl() || it in '\u2028'..'\u202e' || it in '\u2066'..'\u2069' ||
            it == '\u200e' || it == '\u200f'
    }
