package io.github.dsjohnny.oskv

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast

/** Coordinates one foreground voice turn. No audio or UI text is collected in the background. */
class OskvService : AccessibilityService() {
    companion object {
        var active: OskvService? = null
            private set
    }

    private val handler = Handler(Looper.getMainLooper())
    private val review = GestureReview()
    private val overlay by lazy { Overlay(this, ::speak) }
    private val words by lazy { ControlWords(this) }
    private val prefs by lazy { getSharedPreferences("voice", MODE_PRIVATE) }
    private var turn = 0L
    private var pendingWindow: Int? = null
    private var registered = false
    var paused = true
        private set

    private val lockEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) clear()
            if (intent.action == Intent.ACTION_USER_PRESENT && !paused) idle()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (!registered) {
            val filter = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_USER_PRESENT) }
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(lockEvents, filter, RECEIVER_NOT_EXPORTED)
            else registerReceiver(lockEvents, filter)
            registered = true
        }
        active = this
        paused = prefs.getBoolean("paused", false)
        idle()
    }

    private fun unlocked() = getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == false &&
        getSystemService(PowerManager::class.java)?.isInteractive == true

    private fun clear() {
        handler.removeCallbacksAndMessages(null)
        VoiceSession.clear()
        pendingWindow = null
        turn = 0
        NativeTurn.begin(0)
        review.cancel()
        overlay.hide()
    }

    private fun note(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    }

    private fun idle(info: String? = null) {
        clear()
        if (active !== this || paused || !unlocked()) return
        if (!overlay.bubble()) note(getString(R.string.control_overlay))
        else if (info != null) note(info)
    }

    fun pauseBubble() {
        paused = true
        prefs.edit().putBoolean("paused", true).apply()
        clear()
    }

    fun resumeBubble() {
        paused = false
        prefs.edit().putBoolean("paused", false).apply()
        idle()
    }

    @Suppress("DEPRECATION")
    private fun focusedWindow(): Int? = try {
        val list = windows
        try {
            list.singleOrNull { it.isFocused && it.type == AccessibilityWindowInfo.TYPE_APPLICATION }?.id
        } finally {
            if (Build.VERSION.SDK_INT < 33) list.forEach { it.recycle() }
        }
    } catch (_: RuntimeException) {
        null
    }

    fun speak(keyboard: Boolean) {
        if (active !== this || paused || !unlocked()) return
        clear()
        val before = focusedWindow()
        turn = VoiceSession.start { text ->
            val session = turn
            if (text == null) {
                idle()
            } else {
                // Let the transient input activity and its keyboard release focus.
                handler.postDelayed({ process(session, before, text, 0) }, 440L)
            }
        }
        NativeTurn.begin(turn)
        val input = Intent(this, VoiceInputActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
            putExtra("session", turn)
            putExtra("offline", prefs.getBoolean("offline", false))
            putExtra("language", if (prefs.getBoolean("english", false)) "en-US" else "fr-FR")
            putExtra("keyboard", keyboard)
        }
        if (!Launcher.start(this, input)) idle(getString(R.string.control_overlay))
    }

    private fun process(session: Long, before: Int?, text: String, retry: Int) {
        if (turn != session || paused || !unlocked()) return
        if (!validDisplayText(text)) return idle(getString(R.string.control_unknown))
        if (words.stop(text)) return stopListening()
        val command = parseVoice(text) ?: return idle(getString(R.string.control_unknown))
        val current = focusedWindow()
        val needsWindow = command is VoiceCommand.Tap || command is VoiceCommand.Scroll ||
            command is VoiceCommand.Dictate || command == VoiceCommand.Back
        if (needsWindow && (before == null || current != before)) {
            if (before != null && retry < 6) {
                handler.postDelayed({ process(session, before, text, retry + 1) }, 160L)
                return
            }
            return idle(getString(R.string.screen_unavailable))
        }
        fun global(label: Int, code: Int) = ScreenResult.Ready("", getString(label)) {
            performGlobalAction(code)
        }
        val proposed = try {
            when (command) {
                is VoiceCommand.Open -> Launcher.prepare(this, command.app)
                is VoiceCommand.Search -> Launcher.search(this, command.query)
                VoiceCommand.Home -> global(R.string.control_home, GLOBAL_ACTION_HOME)
                VoiceCommand.Back -> global(R.string.control_back, GLOBAL_ACTION_BACK)
                VoiceCommand.Recents -> global(R.string.control_recents, GLOBAL_ACTION_RECENTS)
                VoiceCommand.Stop -> return stopListening()
                VoiceCommand.Help -> {
                    Launcher.start(this, Intent(this, VoiceHome::class.java))
                    return idle()
                }
                else -> ScreenActions(this).prepare(command)
            }
        } catch (_: RuntimeException) {
            return idle(getString(R.string.screen_unavailable))
        }
        if (proposed is ScreenResult.Failure) return idle(proposed.message)
        proposed as ScreenResult.Ready
        if (!validDisplayText(proposed.label)) return idle(getString(R.string.screen_unavailable))
        if (command is VoiceCommand.Tap && words.requiresManualTap(proposed.label)) {
            return idle(getString(R.string.control_manual))
        }
        val title = when (command) {
            is VoiceCommand.Open -> getString(R.string.control_open)
            is VoiceCommand.Tap -> getString(R.string.control_tap)
            is VoiceCommand.Search -> getString(R.string.control_search)
            is VoiceCommand.Dictate -> getString(R.string.control_dictate)
            is VoiceCommand.Scroll -> getString(if (command.down) R.string.control_down else R.string.control_up)
            else -> getString(R.string.control_navigation)
        }
        val detail = listOfNotNull(
            proposed.label, (command as? VoiceCommand.Dictate)?.text, proposed.app.ifBlank { null }
        ).joinToString("\n")
        val mandatory = command is VoiceCommand.Search || command is VoiceCommand.Tap ||
            command is VoiceCommand.Dictate
        val window = if (needsWindow) before else null
        propose(session, window, title, detail, mandatory, proposed.execute)
    }

    private fun propose(
        session: Long, window: Int?, title: String, detail: String,
        mandatory: Boolean, action: () -> Boolean
    ) {
        val id = review.propose(detail, SystemClock.elapsedRealtime())
        pendingWindow = window
        val dispatch = dispatch@{
            if (turn != session) return@dispatch
            pendingWindow = null
            overlay.hide()
            // Remove the overlay before inspecting the application again.
            handler.postDelayed({
                if (turn != session) return@postDelayed
                val approved = review.approve(id, detail, SystemClock.elapsedRealtime())
                val live = if (window == null) 0L else focusedWindow()?.toLong() ?: -1L
                val accepted = !paused && unlocked() && approved == ReviewResult.APPROVED &&
                    NativeTurn.claim(session, id, window?.toLong() ?: 0L, live) &&
                    runCatching { action() }.getOrDefault(false)
                idle(if (accepted) null else getString(R.string.control_stale))
            }, 120L)
            Unit
        }
        if (!mandatory && !prefs.getBoolean("review", true)) return dispatch()
        if (!overlay.review(title, detail, dispatch) { if (turn == session) idle() }) {
            idle(getString(R.string.control_overlay))
            return
        }
        handler.postDelayed({
            if (turn == session) idle(getString(R.string.control_expired))
        }, GestureReview.TIMEOUT_MS)
    }

    private fun stopListening() {
        pauseBubble()
        note(getString(R.string.control_paused))
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val expected = pendingWindow ?: return
        if (focusedWindow() != expected) idle(getString(R.string.control_stale))
    }

    override fun onInterrupt() {
        if (active === this) idle()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (active === this) idle()
    }

    private fun detach() {
        if (registered) unregisterReceiver(lockEvents)
        registered = false
        if (active === this) {
            active = null
            clear()
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        detach()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        detach()
        super.onDestroy()
    }
}
