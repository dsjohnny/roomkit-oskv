package io.github.dsjohnny.oskv

import android.Manifest
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.widget.Toast
import io.github.dsjohnny.oskv.LocalSpeech.Mode
import io.github.dsjohnny.oskv.SpokenCue.Prompt

/** Explicit opt-in for one unlocked session. All state changes run on the main thread. */
internal class HandsFreeService : Service() {
    companion object {
        private const val CHANNEL = "oskv.speech"
        private const val NOTIFICATION = 42
        private const val STOP = "io.github.dsjohnny.oskv.STOP"
        var active: HandsFreeService? = null
            private set
    }

    private val main = Handler(Looper.getMainLooper())
    private var speech: LocalSpeech? = null
    val wake by lazy { WakeSettings.read(getSharedPreferences("voice", MODE_PRIVATE)) }
    private var cue: SpokenCue? = null
    private var mode = Mode.PAUSED
    private var observed: Int? = null
    private var deadline = 0L
    private var question: SpokenReview? = null
    private var messageInput: ((String?) -> Unit)? = null
    private var respond: ((Boolean) -> Unit)? = null
    private var serial = 0L
    private var retrying = false
    var status = R.string.hf_loading
        private set

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP || intent == null) {
            stopListening()
        } else if (active == null) {
            active = this
            try {
                startSession()
            } catch (_: RuntimeException) {
                fail(R.string.hf_failed)
            }
        }
        return START_NOT_STICKY
    }

    private fun startSession() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(
            CHANNEL, getString(R.string.hf_channel), NotificationManager.IMPORTANCE_LOW
        ).apply { setSound(null, null) })
        if (!manager.areNotificationsEnabled() ||
            manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE
        ) return fail(R.string.hf_notifications)
        if (!usable()) return
        if (OskvService.active?.canListen() != true) return stopListening()
        val note = notification()
        if (Build.VERSION.SDK_INT >= 30) {
            startForeground(NOTIFICATION, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION, note)
        }
        cue = SpokenCue(this)
        speech = LocalSpeech(this, wake, onReady = { standby() }, onWake = {
            if (mode == Mode.WAKE && usable()) prompt(Prompt.READY)
        }, onText = ::heard, onError = {
            fail(when (it) {
                "audio" -> R.string.hf_audio_error
                "wake" -> R.string.wake_error
                else -> R.string.hf_failed
            })
        })
        speech?.start()
        main.postDelayed(object : Runnable {
            override fun run() {
                if (usable()) main.postDelayed(this, 1000)
            }
        }, 1000L)
    }

    private fun usable(): Boolean {
        if (active !== this) return false
        if (OskvService.active?.paused != false ||
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ||
            getSystemService(KeyguardManager::class.java).isKeyguardLocked ||
            !getSystemService(PowerManager::class.java).isInteractive ||
            getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL
        ) {
            stopListening()
            return false
        }
        return true
    }

    private fun notification(): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(this, 0, Intent(this, VoiceHome::class.java), flags)
        val stop = PendingIntent.getService(this, 1, Intent(this, javaClass).setAction(STOP), flags)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(getString(R.string.voice_name))
            .setContentText(getString(if (status == R.string.hf_waiting) R.string.wake_listening else status))
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setCategory(Notification.CATEGORY_SERVICE)
            .addAction(Notification.Action.Builder(null, getString(R.string.hf_stop), stop).build())
            .build()
    }

    private fun show(next: Int) {
        if (status == next || active !== this) return
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return stopListening()
        status = next
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification())
    }

    private fun capture(next: Mode, label: Int) {
        if (!usable()) return
        mode = next
        show(label)
        speech?.listen(next)
    }

    private fun standby() {
        if (!usable()) return
        pauseCapture()
        retrying = false
        capture(Mode.WAKE, R.string.hf_waiting)
    }

    fun pauseCapture() {
        serial++
        question = null
        messageInput = null
        respond = null
        observed = null
        mode = Mode.PAUSED
        cue?.cancel()
        speech?.listen(Mode.PAUSED)
    }

    internal fun askMessage(answer: (String?) -> Unit) = prompt(Prompt.MESSAGE, answer)

    private fun endInput() {
        val continuation = messageInput ?: return standby()
        pauseCapture()
        continuation(null)
    }

    private fun prompt(line: Prompt, message: ((String?) -> Unit)? = null) {
        if (!usable()) return
        pauseCapture()
        val token = serial
        show(R.string.hf_cue)
        cue?.say(line) {
            if (serial != token || !usable()) return@say
            observed = OskvService.active?.focusedWindow()
            deadline = SystemClock.elapsedRealtime() + SpokenReview.FOLLOW_UP_MS
            messageInput = message
            capture(Mode.COMMAND, if (message == null) R.string.hf_command else R.string.hf_message)
            main.postDelayed({
                if (serial == token && mode == Mode.COMMAND) endInput()
            }, SpokenReview.FOLLOW_UP_MS)
        }
    }

    private fun heard(text: String) {
        if (!usable()) return
        when (mode) {
            Mode.COMMAND -> {
                if (SystemClock.elapsedRealtime() >= deadline) return endInput()
                val message = messageInput
                val before = observed
                pauseCapture()
                val key = normalizeVoice(text)
                when {
                    key in setOf("stop", "coupe le micro", "arrete", "arreter", "arrete tout") -> stopListening()
                    message != null -> message(text.takeUnless { key in setOf("annule", "annuler", "non", "en veille") })
                    key in setOf("en veille", "veille", "merci", "pause", "annule", "non") -> standby()
                    else -> OskvService.active?.submitLocal(this, before, text)
                }
            }
            Mode.CONFIRM -> decide(text)
            else -> Unit
        }
    }

    fun review(command: VoiceCommand, directCall: Boolean, answer: (Boolean) -> Unit) {
        if (!usable()) return
        pauseCapture()
        val token = serial
        val kind = SpokenReview.kindFor(command)
        val line = Prompt.forCommand(command, directCall)
        respond = answer
        show(R.string.hf_review)
        cue?.say(line) {
            if (serial != token || !usable()) return@say
            question = SpokenReview(token, kind, SystemClock.elapsedRealtime())
            capture(Mode.CONFIRM, R.string.hf_review)
            main.postDelayed({
                if (serial == token && mode == Mode.CONFIRM) finishReview(false)
            }, SpokenReview.ANSWER_MS)
        }
    }

    private fun decide(text: String) {
        when (question?.answer(serial, text, SystemClock.elapsedRealtime())) {
            SpokenReview.Decision.ACCEPT -> finishReview(true)
            SpokenReview.Decision.CANCEL, SpokenReview.Decision.EXPIRED -> finishReview(false)
            SpokenReview.Decision.STOP -> stopListening()
            SpokenReview.Decision.REPEAT -> capture(Mode.CONFIRM, R.string.hf_review)
            null -> Unit
        }
    }

    private fun finishReview(approved: Boolean) {
        val result = respond ?: return
        pauseCapture()
        result(approved)
    }

    fun completed(failed: Boolean, cancelled: Boolean, reading: DeviceAnswer?) {
        if (!usable()) return
        // Avoid keeping a conversation alive indefinitely on background speech.
        if (failed && retrying) return standby()
        retrying = failed
        pauseCapture()
        val token = serial
        if (reading != null) {
            show(R.string.hf_cue)
            cue?.read(reading) { if (serial == token) prompt(Prompt.NEXT) }
            return
        }
        // Allow a foreground transition to settle before recording a fresh target.
        main.postDelayed({
            if (serial == token) prompt(when {
                failed -> Prompt.RETRY
                cancelled -> Prompt.CANCEL
                else -> Prompt.NEXT
            })
        }, 450)
    }

    private fun fail(message: Int) {
        if (active === this) Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        stopListening()
    }

    private fun release() {
        if (active !== this) return
        active = null
        main.removeCallbacksAndMessages(null)
        pauseCapture()
        speech?.close()
        speech = null
        cue?.close()
        cue = null
        OskvService.active?.endLocal(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    fun stopListening() {
        release()
        stopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) = stopListening()

    override fun onDestroy() {
        release()
        super.onDestroy()
    }
}
