package io.github.dsjohnny.oskv

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

/** One user-initiated foreground session. A recognizer is never restarted automatically. */
class VoiceInputActivity : Activity() {
    private val session by lazy { intent.getLongExtra("session", -1L) }
    private val offline by lazy { intent.getBooleanExtra("offline", false) }
    private val handler = Handler(Looper.getMainLooper())
    private var engine: SpeechRecognizer? = null
    private var startPending = true
    private var requestingPermission = false
    private var isResumedForInput = false
    private var closed = false
    private var deadline = 0L

    private lateinit var status: TextView
    private lateinit var retry: Button
    private lateinit var keyboard: Button
    private lateinit var submit: Button
    private lateinit var entry: EditText

    private val listeningLimit = Runnable { closeSession() }
    private val timeout = Runnable {
        if (!closed) {
            Toast.makeText(this, R.string.speech_expired, Toast.LENGTH_SHORT).show()
            closeSession()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (session < 0 || savedInstanceState != null || locked()) {
            closeSession()
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        render()
        deadline = SystemClock.elapsedRealtime() + 75_000L
        handler.postDelayed(timeout, 75_000L)
        if (intent.getBooleanExtra("keyboard", false)) showKeyboard()
    }

    override fun onResume() {
        super.onResume()
        isResumedForInput = true
        beginIfReady()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) beginIfReady() else if (engine != null) closeSession()
    }

    override fun onPause() {
        isResumedForInput = false
        // Android may pause this activity while presenting its own microphone dialog.
        if (!requestingPermission) closeSession()
        super.onPause()
    }

    override fun onDestroy() {
        closeSession()
        super.onDestroy()
    }

    private fun locked() = getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false

    private fun closeSession(text: String? = null) {
        if (closed) return
        closed = true
        val valid = isResumedForInput && hasWindowFocus() && !isFinishing && !locked() &&
            SystemClock.elapsedRealtime() < deadline && !text.isNullOrBlank()
        handler.removeCallbacks(timeout)
        releaseEngine()
        finish()
        if (valid) VoiceSession.deliver(session, text) else VoiceSession.cancel(session)
    }

    private fun releaseEngine() {
        val current = engine ?: return
        // Ignore late callbacks, including callbacks caused by cancel().
        engine = null
        handler.removeCallbacks(listeningLimit)
        runCatching { current.cancel() }
        runCatching { current.destroy() }
    }

    private fun beginIfReady() {
        if (closed || !isResumedForInput || !hasWindowFocus() || !startPending || requestingPermission) return
        if (locked() || SystemClock.elapsedRealtime() >= deadline) return closeSession()
        startPending = false
        if (offline) {
            if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
                return fail(R.string.speech_local_missing)
            }
        } else if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            return fail(R.string.speech_unavailable)
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestingPermission = true
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
            return
        }
        try {
            val current = if (offline) {
                if (Build.VERSION.SDK_INT < 31) return fail(R.string.speech_local_missing)
                SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            } else {
                SpeechRecognizer.createSpeechRecognizer(this)
            }
            engine = current
            handler.postDelayed(listeningLimit, 20_000L)
            current.setRecognitionListener(Listener(current))
            val language = if (intent.getStringExtra("language") == "en-US") "en-US" else "fr-FR"
            current.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                if (offline) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            })
        } catch (_: SecurityException) {
            fail(R.string.speech_permission)
        } catch (_: RuntimeException) {
            fail(if (offline) R.string.speech_local_missing else R.string.speech_failed)
        }
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (closed || code != 1 || !requestingPermission) return
        requestingPermission = false
        if (results.firstOrNull() != PackageManager.PERMISSION_GRANTED) {
            fail(R.string.speech_permission)
        } else {
            startPending = true
            beginIfReady()
        }
    }

    private inner class Listener(private val source: SpeechRecognizer) : RecognitionListener {
        private fun current() = source === engine && isResumedForInput && !closed

        override fun onReadyForSpeech(params: Bundle?) {
            if (current()) status.setText(R.string.speech_ready)
        }

        override fun onBeginningOfSpeech() {
            if (current()) status.setText(R.string.speech_heard)
        }

        override fun onEndOfSpeech() {
            if (current()) status.setText(R.string.speech_processing)
        }

        override fun onResults(results: Bundle?) {
            if (!current()) return
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()?.trim()
            if (text.isNullOrEmpty()) fail(R.string.speech_no_match) else closeSession(text)
        }

        override fun onError(error: Int) {
            if (!current()) return
            fail(when (error) {
                SpeechRecognizer.ERROR_AUDIO, SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> R.string.speech_busy
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> R.string.speech_network
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> R.string.speech_permission
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> R.string.speech_language
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> R.string.speech_no_match
                else -> R.string.speech_failed
            })
        }

        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onPartialResults(partialResults: Bundle?) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun fail(message: Int) {
        releaseEngine()
        status.setText(message)
        retry.visibility = View.VISIBLE
    }

    private fun showKeyboard() {
        startPending = false
        releaseEngine()
        status.setText(R.string.speech_type)
        keyboard.visibility = View.GONE
        entry.visibility = View.VISIBLE
        submit.visibility = View.VISIBLE
        retry.visibility = View.VISIBLE
        entry.requestFocus()
        entry.post {
            if (!closed && entry.hasFocus()) {
                getSystemService(InputMethodManager::class.java)?.showSoftInput(entry, 0)
            }
        }
    }

    private fun submitText() {
        val command = entry.text.toString().trim()
        if (command.isNotEmpty()) closeSession(command)
    }

    private fun listenAgain() {
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(entry.windowToken, 0)
        entry.text.clear()
        entry.visibility = View.GONE
        submit.visibility = View.GONE
        retry.visibility = View.GONE
        keyboard.visibility = View.VISIBLE
        status.setText(R.string.speech_starting)
        startPending = true
        beginIfReady()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun render() {
        val mint = Color.parseColor("#70E5D2")
        val ink = Color.parseColor("#142434")
        val white = Color.parseColor("#F6FBFF")
        val muted = Color.parseColor("#BED1DF")
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(0xAA06121C.toInt())
            setOnApplyWindowInsetsListener { view, padding ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val areas = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or
                        WindowInsets.Type.ime()
                    val safe = padding.getInsets(areas)
                    view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
                }
                padding
            }
        }
        val center = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        scroll.addView(center, MATCH_PARENT, WRAP_CONTENT)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(ink, 24)
            setPadding(dp(22), dp(16), dp(22), dp(22))
        }
        center.addView(card, if (resources.configuration.screenWidthDp >= 520) dp(460) else MATCH_PARENT, WRAP_CONTENT)
        fun add(view: View) {
            card.addView(view, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                topMargin = dp(10)
            })
        }
        fun label(message: Int, size: Float, color: Int) = TextView(this).apply {
            setText(message)
            textSize = size
            setTextColor(color)
            if (color != muted) typeface = Typeface.DEFAULT_BOLD
        }
        fun button(title: Int, primary: Boolean, action: () -> Unit) = Button(this).apply {
            setText(title)
            isAllCaps = false
            textSize = 16f
            minHeight = dp(50)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setTextColor(if (primary) ink else white)
            background = RippleDrawable(
                ColorStateList.valueOf(0x33FFFFFF),
                rounded(if (primary) mint else Color.parseColor("#273B4E"), 14),
                null
            )
            filterTouchesWhenObscured = true
            setOnClickListener { if (!closed && isResumedForInput && hasWindowFocus()) action() }
        }
        add(label(R.string.speech_title, 15f, mint))
        status = label(R.string.speech_starting, 22f, white).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            isAccessibilityHeading = true
        }
        add(status)
        add(label(if (offline) R.string.speech_local else R.string.speech_provider, 15f, muted))
        entry = EditText(this).apply {
            setHint(R.string.speech_hint)
            setTextColor(white)
            setHintTextColor(muted)
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            filters = arrayOf(InputFilter.LengthFilter(512))
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            isSaveEnabled = false
            visibility = View.GONE
            setOnEditorActionListener { _, action, event ->
                when {
                    event?.keyCode == KeyEvent.KEYCODE_ENTER -> {
                        if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) submitText()
                        true
                    }
                    action == EditorInfo.IME_ACTION_DONE -> {
                        submitText()
                        true
                    }
                    else -> false
                }
            }
        }
        add(entry)
        submit = button(R.string.speech_submit, true, ::submitText).apply { visibility = View.GONE }
        add(submit)
        retry = button(R.string.speech_retry, true, ::listenAgain).apply { visibility = View.GONE }
        add(retry)
        keyboard = button(R.string.speech_keyboard, false, ::showKeyboard)
        add(keyboard)
        add(button(R.string.speech_cancel, false) { closeSession() })
        setContentView(scroll)
    }
}
