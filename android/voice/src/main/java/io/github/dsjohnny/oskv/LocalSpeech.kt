package io.github.dsjohnny.oskv

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.zip.ZipInputStream

/**
 * One offline microphone session. Controls and callbacks run on the main thread.
 * A single worker owns the native model and decoders. No audio or transcript is saved.
 */
internal class LocalSpeech(
    context: Context,
    private val wake: WakeSettings,
    private val onReady: () -> Unit,
    private val onWake: () -> Unit,
    private val onText: (String) -> Unit,
    private val onError: (String) -> Unit
) : AutoCloseable {
    enum class Mode { PAUSED, WAKE, COMMAND, CONFIRM }

    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "OSKV local speech") }
    private val audioLock = Any()
    private var recorder: AudioRecord? = null
    private var model: Model? = null
    private var detector: RoomKitWake? = null
    private var started = false
    @Volatile private var closed = false
    @Volatile private var generation = 0L

    fun start() {
        if (closed || started) return
        started = true
        worker.execute {
            if (closed) return@execute
            try {
                val path = installModel(app)
                if (closed) return@execute
                LibVosk.setLogLevel(LogLevel.WARNINGS)
                model = Model(path.absolutePath)
                if (closed) return@execute
                if (wake.roomKit) {
                    try {
                        detector = RoomKitWake(app, wake.targets, wake.sensitivity)
                    } catch (_: Exception) {
                        main.post { if (!closed) onError("wake") }
                        return@execute
                    } catch (_: LinkageError) {
                        main.post { if (!closed) onError("wake") }
                        return@execute
                    }
                }
                main.post { if (!closed) onReady() }
            } catch (_: IOException) {
                main.post { if (!closed) onError("model") }
            } catch (_: RuntimeException) {
                main.post { if (!closed) onError("engine") }
            } catch (_: LinkageError) {
                main.post { if (!closed) onError("engine") }
            }
        }
    }

    /** Exactly one result per listen. Start a new turn explicitly after any prompt. */
    fun listen(mode: Mode) {
        if (closed || !started) return
        val id = ++generation
        stopRecorder()
        if (mode == Mode.PAUSED) return
        worker.execute {
            if (!current(id)) return@execute
            val useRoomKit = wake.useRoomKit(mode)
            val failure = if (useRoomKit) "wake" else "engine"
            val result = try {
                if (useRoomKit) {
                    val native = checkNotNull(detector)
                    native.reset()
                    capture(id) { samples, count ->
                        if (native.process(samples, count)) wake.phrase else null
                    }
                } else {
                    recognize(id, mode)
                }
            } catch (_: MicrophoneUnavailable) {
                deliver(id) { onError("audio") }
                return@execute
            } catch (_: Exception) {
                deliver(id) { onError(failure) }
                return@execute
            } catch (_: LinkageError) {
                deliver(id) { onError(failure) }
                return@execute
            }
            if (result != null) deliver(id) {
                if (mode == Mode.WAKE) onWake() else onText(result)
            }
        }
    }

    private fun current(id: Long) = !closed && id == generation

    private fun deliver(id: Long, callback: () -> Unit) {
        main.post { if (current(id)) callback() }
    }

    private class MicrophoneUnavailable : Exception()

    @SuppressLint("MissingPermission") // Permission is checked immediately before constructing AudioRecord.
    private fun openRecorder(): AudioRecord {
        if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            throw MicrophoneUnavailable()
        }
        try {
            val channel = AudioFormat.CHANNEL_IN_MONO
            val format = AudioFormat.ENCODING_PCM_16BIT
            val minimum = AudioRecord.getMinBufferSize(RATE, channel, format)
            if (minimum <= 0) throw MicrophoneUnavailable()
            return AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, channel, format, maxOf(minimum, RATE)
            )
        } catch (_: RuntimeException) {
            throw MicrophoneUnavailable()
        }
    }

    private fun recognize(id: Long, mode: Mode): String? {
        val data = checkNotNull(model)
        val decoder = when (mode) {
            Mode.WAKE -> Recognizer(data, RATE.toFloat(), WAKE_GRAMMAR)
            Mode.CONFIRM -> Recognizer(data, RATE.toFloat(), CONFIRM_GRAMMAR)
            Mode.COMMAND -> Recognizer(data, RATE.toFloat())
            Mode.PAUSED -> return null
        }
        return decoder.use {
            decoder.setWords(mode != Mode.COMMAND)
            capture(id) { samples, count ->
                if (!decoder.acceptWaveForm(samples, count)) return@capture null
                // Only complete utterances are eligible. Partial hypotheses never dispatch.
                val result = JSONObject(decoder.result)
                val text = result.optString("text").trim()
                if (text.isEmpty()) return@capture null
                when (mode) {
                    Mode.WAKE -> text.takeIf { it == WAKE_WORDS && confident(result, it, 0.85) }
                    Mode.COMMAND -> text
                    Mode.CONFIRM -> if (text in ANSWERS && confident(result, text, 0.93)) text else "[unk]"
                    Mode.PAUSED -> null
                }
            }
        }
    }

    private fun capture(id: Long, process: (ShortArray, Int) -> String?): String? {
        if (!current(id)) return null
        val input = openRecorder()
        val samples = ShortArray(RATE / 10)
        try {
            synchronized(audioLock) {
                if (!current(id)) return null
                if (input.state != AudioRecord.STATE_INITIALIZED) throw MicrophoneUnavailable()
                recorder = input
                try {
                    input.startRecording()
                } catch (_: RuntimeException) {
                    throw MicrophoneUnavailable()
                }
                if (input.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw MicrophoneUnavailable()
            }
            while (current(id)) {
                val count = input.read(samples, 0, samples.size, AudioRecord.READ_BLOCKING)
                if (!current(id)) return null
                if (count <= 0) throw MicrophoneUnavailable()
                process(samples, count)?.let { return it }
            }
            return null
        } finally {
            samples.fill(0)
            stopRecorder()
            input.release()
        }
    }

    // Stop also unblocks a pending read immediately on pause, lock or service shutdown.
    private fun stopRecorder() {
        synchronized(audioLock) {
            val input = recorder ?: return
            recorder = null
            try {
                input.stop()
            } catch (_: IllegalStateException) {
                // Capture may have been interrupted by the OS. The worker always releases it.
            }
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        stopRecorder()
        main.removeCallbacksAndMessages(null)
        worker.execute {
            try {
                detector?.close()
            } finally {
                detector = null
                model?.close()
                model = null
            }
        }
        worker.shutdown()
    }

    private companion object {
        const val RATE = 16_000
        const val MODEL_NAME = "vosk-model-small-fr-0.22"
        const val WAKE_WORDS = "ok room kit"
        val ANSWERS = listOf("oui", "non", "je confirme", "oui je confirme", "annule", "stop", "arrête", "coupe le micro")
        // Give the decoder negative alternatives rather than forcing speech into an affirmative.
        val DISTRACTORS = listOf(
            "je ne confirme pas", "non je refuse", "non merci", "je ne veux pas",
            "ne confirme pas", "pas maintenant", "oui mais non", "je ne sais pas",
            "je refuse", "ne coupe pas le micro", "oui ou non", "je pense que oui",
            "pas du tout", "je dis non", "surtout pas"
        )
        val WAKE_GRAMMAR = JSONArray(listOf(WAKE_WORDS, "[unk]")).toString()
        val CONFIRM_GRAMMAR = JSONArray(ANSWERS + DISTRACTORS + "[unk]").toString()

        fun confident(result: JSONObject, text: String, threshold: Double): Boolean {
            val words = result.optJSONArray("result") ?: return false
            val expected = text.split(' ')
            if (words.length() != expected.size) return false
            return expected.indices.all { i ->
                val word = words.optJSONObject(i)
                word != null && word.optString("word") == expected[i] &&
                    word.optDouble("conf") in threshold..1.0
            }
        }

        /** The packaged, hash-pinned model is unpacked once. Never expose a partial directory. */
        @Synchronized
        fun installModel(context: Context): File {
            val home = context.noBackupFilesDir
            val model = File(home, MODEL_NAME)
            if (model.isDirectory) return model
            val stage = File(home, "$MODEL_NAME.partial")
            stage.deleteRecursively()
            if (!stage.mkdir()) throw IOException("Cannot create model directory")
            try {
                val prefix = stage.canonicalPath + File.separator
                ZipInputStream(context.assets.open("$MODEL_NAME.zip").buffered()).use { input ->
                    while (true) {
                        val entry = input.nextEntry ?: break
                        if (!entry.name.startsWith("$MODEL_NAME/")) throw IOException("Unexpected model file")
                        if (entry.isDirectory) continue
                        val file = File(stage, entry.name.substringAfter('/'))
                        if (!file.canonicalPath.startsWith(prefix)) throw IOException("Invalid model path")
                        file.parentFile?.mkdirs()
                        file.outputStream().use { input.copyTo(it) }
                    }
                }
                if (!File(stage, "am/final.mdl").isFile || !stage.renameTo(model)) {
                    throw IOException("Cannot install model")
                }
                return model
            } finally {
                stage.deleteRecursively()
            }
        }
    }
}
