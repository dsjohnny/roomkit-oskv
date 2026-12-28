package io.github.dsjohnny.oskv

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

/** Phone setup, one-shot input and explicit hands-free opt-in. */
class VoiceHome : Activity() {
    private val preferences by lazy { getSharedPreferences("voice", MODE_PRIVATE) }
    private val mint = Color.parseColor("#70E5D2")
    private val navy = Color.parseColor("#142434")
    private val white = Color.parseColor("#F6FBFF")
    private val muted = Color.parseColor("#BED1DF")
    private lateinit var state: TextView
    private lateinit var hint: TextView
    private lateinit var controls: LinearLayout
    private lateinit var setup: Button
    private lateinit var pause: Button
    private lateinit var handsFree: Button
    private var startWhenVisible = false
    private lateinit var commands: TextView
    private lateinit var language: TextView
    private lateinit var privacy: TextView
    private lateinit var wakeSummary: TextView
    private var lastState = 0

    // Returning from Settings can precede onServiceConnected. Observe only while visible.
    private val refresh = object : Runnable {
        override fun run() {
            syncControls()
            state.postDelayed(this, 1000)
        }
    }

    override fun onResume() {
        super.onResume()
        refresh.run()
        startIfReady()
    }

    override fun onPause() {
        state.removeCallbacks(refresh)
        super.onPause()
    }

    // The test build can coexist with Voice. Name the exact service in Settings.
    private fun setupText(id: Int) = getString(id, getString(R.string.voice_name))

    private fun syncControls() {
        val service = OskvService.active
        val listening = HandsFreeService.active
        val title = when {
            listening != null -> listening.status
            service == null -> R.string.home_off
            service.paused -> R.string.home_paused
            else -> R.string.home_ready
        }
        if (title == lastState) return
        lastState = title
        state.text = when {
            listening != null && title == R.string.hf_waiting -> getString(title, listening.wake.phrase)
            title == R.string.home_off -> setupText(title)
            else -> getString(title)
        }
        handsFree.setText(if (listening == null) R.string.hf_start else R.string.hf_stop)
        handsFree.isEnabled = service != null
        state.setTextColor(if (title == R.string.home_ready || listening != null) mint else white)
        hint.text = when {
            listening != null -> getString(R.string.hf_help)
            title == R.string.home_ready -> getString(R.string.home_bubble)
            title == R.string.home_paused -> getString(R.string.home_resume_help)
            else -> setupText(R.string.home_intro)
        }
        controls.visibility = if (service != null) View.VISIBLE else View.GONE
        setup.visibility = if (service == null) View.VISIBLE else View.GONE
        pause.setText(if (service?.paused == true) R.string.home_resume else R.string.home_pause)
    }

    private fun accessibility() {
        AlertDialog.Builder(this)
            .setTitle(R.string.home_settings)
            .setMessage(setupText(R.string.home_disclosure))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.home_accept) { _, _ ->
                try {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(this, setupText(R.string.home_settings_missing), Toast.LENGTH_LONG).show()
                }
            }.show()
    }

    private fun toggleHandsFree() {
        HandsFreeService.active?.let {
            it.stopListening()
            syncControls()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.hf_title)
            .setMessage(getString(R.string.hf_disclosure, WakeSettings.read(preferences).phrase))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.hf_accept) { _, _ ->
                val required = mutableListOf(Manifest.permission.RECORD_AUDIO)
                if (Build.VERSION.SDK_INT >= 33) required.add(Manifest.permission.POST_NOTIFICATIONS)
                val missing = required.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
                if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), 52)
                else {
                    startWhenVisible = true
                    startIfReady()
                }
            }.show()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code != 52) return
        if (results.isEmpty() || results.any { it != PackageManager.PERMISSION_GRANTED }) {
            Toast.makeText(this, R.string.hf_permissions, Toast.LENGTH_LONG).show()
            return
        }
        startWhenVisible = true
        startIfReady()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) startIfReady()
    }

    private fun startIfReady() {
        if (!startWhenVisible || !hasWindowFocus() || isFinishing || isDestroyed) return
        startWhenVisible = false
        val service = OskvService.active ?: return
        if (service.paused) service.resumeBubble()
        if (!service.canListen()) return
        try {
            startForegroundService(Intent(this, HandsFreeService::class.java))
        } catch (_: RuntimeException) {
            Toast.makeText(this, R.string.hf_failed, Toast.LENGTH_LONG).show()
        }
    }

    private fun requestInput(keyboard: Boolean) {
        val service = OskvService.active ?: return accessibility()
        if (service.paused) service.resumeBubble()
        service.speak(keyboard)
    }

    private fun toggleBubble() {
        val service = OskvService.active ?: return accessibility()
        if (service.paused) service.resumeBubble() else service.pauseBubble()
        syncControls()
    }

    private fun describeWake() {
        val settings = WakeSettings.read(preferences)
        val sensitivity = resources.getStringArray(R.array.wake_sensitivities)
        wakeSummary.text = if (settings.roomKit) getString(
            R.string.wake_summary, settings.phrase, sensitivity[WakeSettings.sensitivities.indexOf(settings.sensitivity)]
        ) else getString(R.string.wake_summary_vosk)
    }

    private fun editWake() {
        HandsFreeService.active?.stopListening()
        syncControls()
        val current = WakeSettings.read(preferences)
        val form = column().apply { setPadding(dp(22), dp(12), dp(22), dp(16)) }
        val scroll = ScrollView(this).apply { addView(form, MATCH_PARENT, WRAP_CONTENT) }
        fun choice(title: String) = RadioButton(this).apply {
            id = View.generateViewId()
            text = title
            setTextColor(white)
            minHeight = dp(48)
            filterTouchesWhenObscured = true
        }
        val roomKit = choice(getString(R.string.wake_roomkit))
        val vosk = choice(getString(R.string.wake_vosk))
        val engines = RadioGroup(this).apply {
            addView(roomKit)
            addView(vosk)
            check(if (current.roomKit) roomKit.id else vosk.id)
        }
        form.add(engines)
        val custom = column()
        val phrase = EditText(this).apply {
            id = View.generateViewId()
            setText(current.customPhrase)
            setTextColor(white)
            setSingleLine()
            isSaveEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            minHeight = dp(48)
        }
        custom.add(label(R.string.wake_phrase, 16f, white).apply { labelFor = phrase.id })
        custom.add(phrase, 4)
        custom.add(label(R.string.wake_hint, 14f), 6)
        custom.add(label(R.string.wake_sensitivity, 16f, white), 18)
        val levels = resources.getStringArray(R.array.wake_sensitivities).map(::choice)
        val sensitivity = RadioGroup(this).apply {
            levels.forEach { addView(it) }
            check(levels[WakeSettings.sensitivities.indexOf(current.sensitivity)].id)
        }
        custom.add(sensitivity, 4)
        custom.add(label(R.string.wake_notice, 14f), 6)
        form.add(custom, 12)
        custom.visibility = if (current.roomKit) View.VISIBLE else View.GONE
        engines.setOnCheckedChangeListener { _, selected ->
            custom.visibility = if (selected == roomKit.id) View.VISIBLE else View.GONE
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.wake_settings)
            .setView(scroll)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.wake_save, null)
            .create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).apply {
            filterTouchesWhenObscured = true
            setOnClickListener {
                val settings = WakeSettings.create(
                    if (roomKit.isChecked) WakeSettings.ROOMKIT else WakeSettings.VOSK,
                    WakeSettings.sensitivities[levels.indexOfFirst { it.isChecked }],
                    if (roomKit.isChecked) phrase.text.toString() else current.customPhrase
                )
                if (settings == null) {
                    phrase.requestFocus()
                    phrase.error = getString(R.string.wake_hint)
                    return@setOnClickListener
                }
                settings.save(preferences)
                describeWake()
                dialog.dismiss()
            }
        }
    }

    private fun syncOptions() {
        val english = preferences.getBoolean("english", false)
        val offline = preferences.getBoolean("offline", false)
        language.setText(if (english) R.string.home_en_selected else R.string.home_fr_selected)
        commands.setText(if (english) R.string.home_commands_en else R.string.home_commands_fr)
        privacy.setText(if (offline) R.string.home_local_hint else R.string.home_privacy)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this).apply {
            setOnApplyWindowInsetsListener { view, insets ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val bars = insets.getInsets(
                        WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                    )
                    view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                }
                insets
            }
        }
        val center = LinearLayout(this).apply { gravity = Gravity.CENTER_HORIZONTAL }
        scroll.addView(center, MATCH_PARENT, WRAP_CONTENT)
        val page = column().apply { setPadding(dp(18), dp(18), dp(18), dp(32)) }
        center.addView(page, if (resources.configuration.screenWidthDp >= 560) dp(540) else MATCH_PARENT, WRAP_CONTENT)
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, dp(48), dp(48))
        val name = column().apply { setPadding(dp(14), 0, 0, 0) }
        name.add(label(R.string.voice_name, 23f, white))
        name.add(label(R.string.home_subtitle, 14f))
        header.addView(name)
        page.add(header)

        val main = card()
        state = label(R.string.voice_name, 22f, white).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        main.add(state)
        hint = label(R.string.home_intro).apply { text = setupText(R.string.home_intro) }
        main.add(hint, 6)
        privacy = label(R.string.home_privacy, 14f)
        main.add(privacy, 10)
        setup = button(R.string.home_enable, true, ::accessibility)
        main.add(setup, 16)
        controls = column()
        handsFree = button(R.string.hf_start, true, ::toggleHandsFree)
        controls.add(handsFree, 14)
        controls.add(button(R.string.home_speak, false) { requestInput(false) }, 14)
        controls.add(button(R.string.home_keyboard) { requestInput(true) }, 8)
        pause = button(R.string.home_pause, false, ::toggleBubble)
        controls.add(pause, 8)
        main.add(controls)
        page.add(main, 20)

        val favorites = card()
        favorites.add(button(R.string.home_favorites) {
            startActivity(Intent(this, ContactsActivity::class.java))
        })
        favorites.add(label(R.string.home_phone_help, 15f, white), 12)
        page.add(favorites, 14)

        val wake = card()
        wake.add(button(R.string.wake_settings, action = ::editWake))
        wakeSummary = label(R.string.wake_settings, 16f, white)
        wake.add(wakeSummary, 12)
        wake.add(label(R.string.wake_help, 14f), 8)
        page.add(wake, 14)
        describeWake()

        val examples = card()
        examples.add(label(R.string.home_examples, 19f, white))
        commands = label(R.string.home_commands_fr).apply { setLineSpacing(dp(4).toFloat(), 1f) }
        examples.add(commands, 10)
        examples.add(label(R.string.home_daily_help), 10)
        page.add(examples, 14)

        val options = card()
        options.add(label(R.string.home_options, 19f, white))
        options.add(option(R.string.home_english, "english", false), 8)
        language = label(R.string.home_fr_selected, 14f)
        options.add(language)
        options.add(option(R.string.home_offline, "offline", false), 8)
        options.add(option(R.string.home_review, "review", true), 8)
        options.add(label(R.string.home_warning, 14f))
        page.add(options, 14)
        page.add(button(R.string.home_settings, false, ::accessibility), 14)
        syncOptions()
        syncControls()
        setContentView(scroll)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private fun shape(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun card() = column().apply {
        setPadding(dp(18), dp(18), dp(18), dp(18))
        background = shape(navy, 22)
    }

    private fun LinearLayout.add(child: View, top: Int = 0) {
        addView(child, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            topMargin = dp(top)
        })
    }

    private fun label(textId: Int, size: Float = 16f, color: Int = muted) = TextView(this).apply {
        setText(textId)
        textSize = size
        setTextColor(color)
        if (color == white) {
            typeface = Typeface.DEFAULT_BOLD
            isAccessibilityHeading = true
        }
    }

    private fun button(title: Int, primary: Boolean = false, action: () -> Unit) =
        Button(this).apply {
            setText(title)
            isAllCaps = false
            textSize = 16f
            minHeight = dp(50)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setTextColor(if (primary) navy else white)
            background = RippleDrawable(
                ColorStateList.valueOf(0x33FFFFFF),
                shape(if (primary) mint else Color.parseColor("#273B4E"), 14),
                null
            )
            filterTouchesWhenObscured = true
            setOnClickListener { if (hasWindowFocus()) action() }
        }

    private fun option(title: Int, key: String, initial: Boolean) = CheckBox(this).apply {
        setText(title)
        textSize = 16f
        setTextColor(white)
        minHeight = dp(48)
        filterTouchesWhenObscured = true
        isChecked = preferences.getBoolean(key, initial)
        setOnCheckedChangeListener { _, checked ->
            preferences.edit().putBoolean(key, checked).apply()
            syncOptions()
        }
    }
}
