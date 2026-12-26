package io.github.dsjohnny.oskv

import android.content.Context
import org.json.JSONObject

/** Reuse both desktop lexicons, including when a French command names an English control. */
internal class ControlWords(context: Context) {
    private val groups = mutableMapOf<String, MutableSet<String>>()

    init {
        for (locale in listOf("en", "fr")) {
            val controls = context.assets.open("$locale.controls.json").bufferedReader().use {
                JSONObject(it.readText())
            }
            for (name in listOf("stop", "delete", "delete_verb", "send", "pay", "publish")) {
                val words = groups.getOrPut(name) { mutableSetOf() }
                val entries = controls.getJSONArray(name)
                for (i in 0 until entries.length()) words.add(normalizeVoice(entries.getString(i)))
            }
        }
    }

    fun stop(text: String) = normalizeVoice(text) in groups.getValue("stop")

    fun requiresManualTap(label: String): Boolean {
        val normal = normalizeVoice(label)
        return groups.any { (action, words) ->
            action != "stop" && words.any { normal == it || normal.startsWith("$it ") }
        }
    }
}
