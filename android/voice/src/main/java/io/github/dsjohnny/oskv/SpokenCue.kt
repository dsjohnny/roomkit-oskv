package io.github.dsjohnny.oskv

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Speak only fixed French prompts and device readings, never screen contents, app labels or transcripts. */
internal class SpokenCue(context: Context) {
    enum class Prompt(val phrase: String) {
        READY("Je t'écoute."),
        NEXT("Et ensuite ?"),
        RETRY("Commande non reconnue. Réessaie."),
        OPEN("Ouvrir cette application ?"),
        CALCULATOR("Ouvrir la calculatrice ?"),
        SETTINGS("Ouvrir les paramètres ?"),
        YOUTUBE("Ouvrir YouTube ?"),
        HOME("Retourner à l'accueil ?"),
        BACK("Revenir en arrière ?"),
        RECENTS("Afficher les applications récentes ?"),
        DOWN("Faire défiler vers le bas ?"),
        UP("Faire défiler vers le haut ?"),
        LOUDER("Monter le volume ?"),
        QUIETER("Baisser le volume ?"),
        PAUSE("Mettre en pause ?"),
        RESUME("Reprendre la lecture ?"),
        MESSAGE("Quel message ?"),
        DIAL("Vérifie le numéro pour ouvrir le composeur."),
        CALL("Vérifie le numéro. Appeler maintenant ?"),
        SMS("Vérifie le brouillon. Tu pourras l'envoyer dans Messages."),
        TIMER("Vérifie la durée du minuteur."),
        ALARM("Vérifie l'heure du réveil."),
        ROUTE("Vérifie la destination avant d'ouvrir Google Maps."),
        SEARCH("Vérifie la recherche. Dis je confirme, ou non."),
        TOUCH("Vérifie l'écran. Touche pour valider, ou dis non."),
        CANCEL("Annulé. Et ensuite ?");

        companion object {
            fun forCommand(command: VoiceCommand, directCall: Boolean = false): Prompt = when (command) {
                is VoiceCommand.Communicate -> when (command.request) {
                    is Communication.Call -> if (directCall) CALL else DIAL
                    is Communication.Sms -> SMS
                }
                is VoiceCommand.Daily -> when (command.request) {
                    is DailyRequest.Timer -> TIMER
                    is DailyRequest.Alarm -> ALARM
                    is DailyRequest.Route -> ROUTE
                }
                is VoiceCommand.Ask -> NEXT
                is VoiceCommand.Search -> SEARCH
                is VoiceCommand.Open -> when (command.app) {
                    "calculatrice", "calculette", "calculator" -> CALCULATOR
                    "reglages", "parametres", "parametres du telephone", "settings" -> SETTINGS
                    "youtube", "you tube" -> YOUTUBE
                    else -> OPEN
                }
                VoiceCommand.Home -> HOME
                VoiceCommand.Back -> BACK
                VoiceCommand.Recents -> RECENTS
                is VoiceCommand.Scroll -> if (command.down) DOWN else UP
                is VoiceCommand.Media -> when (command.action) {
                    MediaAction.VOLUME_UP -> LOUDER
                    MediaAction.VOLUME_DOWN -> QUIETER
                    MediaAction.PAUSE -> PAUSE
                    MediaAction.RESUME -> RESUME
                }
                is VoiceCommand.Tap, is VoiceCommand.Dictate, VoiceCommand.Stop, VoiceCommand.Help -> TOUCH
            }
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null
    private var ready = false
    private var serial = 0L
    private var pending: (() -> Unit)? = null
    private var tone: ToneGenerator? = null

    init {
        engine = runCatching {
            TextToSpeech(context.applicationContext) { status ->
                main.post { if (status == TextToSpeech.SUCCESS) configure() }
            }
        }.getOrNull()
    }

    private fun configure() {
        val tts = engine ?: return
        ready = runCatching {
            val voice = tts.voices.orEmpty().filter {
                it.locale.language == Locale.FRENCH.language && !it.isNetworkConnectionRequired &&
                    TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
            }.maxByOrNull { if (it.locale.country == "FR") 1 else 0 } ?: return
            tts.setVoice(voice) == TextToSpeech.SUCCESS &&
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) = Unit
                    override fun onDone(id: String?) = complete(id)
                    @Suppress("OVERRIDE_DEPRECATION") // Required by UtteranceProgressListener.
                    override fun onError(id: String?) = complete(id)
                    private fun complete(id: String?) {
                        main.post { if (id == serial.toString()) finish() }
                    }
                }) == TextToSpeech.SUCCESS
        }.getOrDefault(false)
    }

    fun say(prompt: Prompt, after: () -> Unit) = speak(prompt.phrase, after)
    fun read(answer: DeviceAnswer, after: () -> Unit) = speak(answer.phrase, after)

    private fun speak(phrase: String, after: () -> Unit) {
        cancel()
        pending = after
        val id = serial
        val speaking = ready && runCatching {
            engine?.speak(phrase, TextToSpeech.QUEUE_FLUSH, null, id.toString()) == TextToSpeech.SUCCESS
        }.getOrDefault(false)
        if (!speaking) {
            tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 35) }.getOrNull()
            tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 100)
        }
        main.postDelayed({
            if (serial == id && pending != null) {
                if (speaking) engine?.stop()
                finish()
            }
        }, if (speaking) 5400L else 150L)
    }

    private fun finish() {
        val next = pending ?: return
        pending = null
        tone?.release()
        tone = null
        val id = serial
        // Keep the speaker tail out of the next recording.
        main.postDelayed({ if (id == serial) next() }, 260L)
    }

    fun cancel() {
        serial++
        pending = null
        engine?.stop()
        tone?.release()
        tone = null
    }

    fun close() {
        cancel()
        engine?.shutdown()
        engine = null
        ready = false
    }
}
