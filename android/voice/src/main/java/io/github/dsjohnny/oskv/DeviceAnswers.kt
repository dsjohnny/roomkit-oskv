package io.github.dsjohnny.oskv

import android.content.Context
import android.os.BatteryManager
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class DeviceQuestion { TIME, DATE, BATTERY }

internal fun deviceQuestion(key: String) = when (key) {
    "quelle heure est il", "quelle heure il est", "il est quelle heure", "donne moi l heure",
    "quelle heure", "what time is it" -> DeviceQuestion.TIME
    "quelle est la date", "quelle est la date du jour", "quel jour sommes nous", "on est quel jour",
    "quel jour on est", "quelle date sommes nous", "date du jour", "what day is it" -> DeviceQuestion.DATE
    "batterie", "niveau de batterie", "niveau de la batterie", "combien de batterie",
    "combien de batterie reste t il", "quel est le niveau de batterie", "battery level" -> DeviceQuestion.BATTERY
    else -> null
}

/** Only device-derived values can reach speech synthesis. */
internal class DeviceAnswer private constructor(val phrase: String) {
    companion object {
        fun read(context: Context, question: DeviceQuestion): DeviceAnswer {
            val charge = if (question == DeviceQuestion.BATTERY)
                context.getSystemService(BatteryManager::class.java)
                    .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            else -1
            return format(question, LocalDateTime.now(), charge)
        }

        fun format(question: DeviceQuestion, now: LocalDateTime, charge: Int) = DeviceAnswer(
            when (question) {
                DeviceQuestion.TIME -> "Il est " + now.format(DateTimeFormatter.ofPattern("HH 'h' mm", Locale.FRANCE)) + "."
                DeviceQuestion.DATE -> "Nous sommes le " +
                    now.format(DateTimeFormatter.ofPattern("EEEE d MMMM uuuu", Locale.FRANCE)) + "."
                DeviceQuestion.BATTERY -> if (charge in 0..100) "Batterie à $charge %."
                    else "Niveau de batterie indisponible."
            }
        )
    }
}
