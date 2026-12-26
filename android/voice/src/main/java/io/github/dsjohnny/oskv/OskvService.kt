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
    private var local: HandsFreeService? = null
    var paused = true
        private set

    private val lockEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                HandsFreeService.active?.stopListening()
                clear()
            }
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
        local = null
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

    private fun idle(info: String? = null, cancelled: Boolean = false) {
        val owner = local
        clear()
        if (active !== this || paused || !unlocked()) return
        if (!overlay.bubble()) note(getString(R.string.control_overlay))
        else if (info != null) note(info)
        owner?.completed(info != null, cancelled)
    }

    fun pauseBubble() {
        paused = true
        HandsFreeService.active?.stopListening()
        prefs.edit().putBoolean("paused", true).apply()
        clear()
    }

    fun resumeBubble() {
        paused = false
        prefs.edit().putBoolean("paused", false).apply()
        idle()
    }

    @Suppress("DEPRECATION")
    internal fun focusedWindow(): Int? = try {
        val list = windows
        try {
            list.singleOrNull { it.isFocused && it.type == AccessibilityWindowInfo.TYPE_APPLICATION }?.id
        } finally {
            if (Build.VERSION.SDK_INT < 33) list.forEach { it.recycle() }
        }
    } catch (_: RuntimeException) {
        null
    }

    internal fun submitLocal(owner: HandsFreeService, before: Int?, text: String) {
        if (owner !== HandsFreeService.active || paused || !unlocked() || turn != 0L) {
            owner.stopListening()
            return
        }
        clear()
        local = owner
        turn = VoiceSession.nextTurn()
        NativeTurn.begin(turn)
        process(turn, before, text, 0)
    }

    internal fun endLocal(owner: HandsFreeService) {
        if (local === owner) idle(cancelled = true)
    }

    internal fun canListen(): Boolean = active === this && turn == 0L && !paused && unlocked()

    fun speak(keyboard: Boolean) {
        HandsFreeService.active?.stopListening()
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
                is VoiceCommand.Search -> Launcher.search(this, command.query, command.youtube)
                is VoiceCommand.Media -> MediaActions.prepare(this, command)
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
            is VoiceCommand.Search -> getString(if (command.youtube) R.string.control_youtube else R.string.control_search)
            is VoiceCommand.Media -> getString(R.string.control_media)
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
        propose(session, window, title, detail, mandatory, command, proposed.execute)
    }

    private fun propose(
        session: Long, window: Int?, title: String, detail: String,
        mandatory: Boolean, command: VoiceCommand, action: () -> Boolean
    ) {
        val kind = SpokenReview.kindFor(command)
        val id = review.propose(detail, SystemClock.elapsedRealtime())
        pendingWindow = window
        var decided = false
        val dispatch = dispatch@{
            if (turn != session || decided) return@dispatch
            decided = true
            local?.pauseCapture()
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
        val cancel = { if (!decided && turn == session) idle(cancelled = true) }
        val display = if (local == null) detail else {
            val instruction = when (kind) {
                SpokenReview.Kind.ORDINARY -> R.string.hf_answer
                SpokenReview.Kind.SEARCH -> R.string.hf_answer_search
                SpokenReview.Kind.TOUCH -> R.string.hf_answer_touch
            }
            detail + "\n" + getString(instruction)
        }
        if (!overlay.review(title, display, dispatch, cancel, voice = local != null)) {
            idle(getString(R.string.control_overlay))
            return
        }
        local?.review(command) { approved -> if (approved) dispatch() else cancel() }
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
        if (active === this) {
            HandsFreeService.active?.stopListening()
            idle()
        }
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
            HandsFreeService.active?.stopListening()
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
