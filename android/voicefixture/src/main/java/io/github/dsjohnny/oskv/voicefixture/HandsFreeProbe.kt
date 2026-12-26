package io.github.dsjohnny.oskv.voicefixture

import android.app.Activity
import android.app.Instrumentation
import android.app.UiAutomation
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo

/** Drive Voice controls only on the API 31 CI emulator. */
class HandsFreeProbe : Instrumentation() {
    private val voice = "io.github.dsjohnny.oskv.voice"
    private var phase: String? = null

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        phase = arguments?.getString("phase")
        start()
    }

    override fun onStart() {
        val result = runCatching {
            check(Build.VERSION.SDK_INT == 31 && Build.HARDWARE in setOf("ranchu", "goldfish"))
            val ui = checkNotNull(getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES))
            when (phase) {
                "start" -> {
                    await(ui, "Start hands-free", click = true)
                    await(ui, "Start listening", click = true)
                    await(ui, "Say OK RoomKit", timeout = 60_000)
                }
                "favorites" -> {
                    await(ui, "Voice favorites", click = true)
                    await(ui, "New favorite")
                    await(ui, "Back to OSKV Voice", click = true)
                    await(ui, "Start hands-free")
                }
                "stop" -> {
                    await(ui, "Stop hands-free", click = true)
                    await(ui, "Start hands-free")
                }
                else -> error("Invalid probe phase")
            }
        }
        val code = if (result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED
        finish(code, Bundle().apply {
            putString("oskv", if (result.isSuccess) phase else "failed")
        })
    }

    @Suppress("DEPRECATION")
    private fun await(ui: UiAutomation, label: String, click: Boolean = false, timeout: Long = 12_000) {
        sendStatus(1, Bundle().apply { putString("expected", label) })
        val deadline = SystemClock.elapsedRealtime() + timeout
        while (SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(200)
            val root = ui.rootInActiveWindow ?: continue
            val nodes = try {
                if (root.packageName?.toString() != voice) continue
                root.findAccessibilityNodeInfosByText(label)
            } finally {
                root.recycle()
            }
            try {
                // Never interact with permission prompts or another app's controls.
                val target = nodes.singleOrNull {
                    it.packageName?.toString() == voice && it.text?.toString().equals(label, true)
                } ?: continue
                if (!target.isVisibleToUser) {
                    target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)
                    continue
                }
                if (!click) return
                if (target.className?.toString() == "android.widget.Button" && target.isClickable &&
                    target.isEnabled && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                ) return
            } finally {
                nodes.forEach { it.recycle() }
            }
        }
        error("Missing Voice control")
    }
}
