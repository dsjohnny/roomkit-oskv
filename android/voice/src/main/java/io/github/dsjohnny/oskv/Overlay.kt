package io.github.dsjohnny.oskv

import android.accessibilityservice.AccessibilityService
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.roundToInt

/** A single non-focusable accessibility window. All operations run on the service UI thread. */
class Overlay(
    private val service: AccessibilityService,
    private val onSpeak: (keyboard: Boolean) -> Unit
) {
    private val theme = ContextThemeWrapper(service, R.style.VoiceTheme)
    private val manager get() = service.getSystemService(WindowManager::class.java)
    private val navy = Color.parseColor("#142434")
    private val mint = Color.parseColor("#70E5D2")
    private val white = Color.parseColor("#F6FBFF")
    private var current: View? = null
    private var position: Point? = null

    private fun dp(value: Int) = (value * service.resources.displayMetrics.density).roundToInt()

    @Suppress("DEPRECATION")
    private fun workArea(): Point {
        val wm = checkNotNull(manager)
        if (Build.VERSION.SDK_INT >= 30) {
            val metrics = wm.currentWindowMetrics
            val bars = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            return Point(
                metrics.bounds.width() - bars.left - bars.right,
                metrics.bounds.height() - bars.top - bars.bottom
            )
        }
        return Point().also { wm.defaultDisplay.getSize(it) }
    }

    private fun params(name: String, width: Int, height: Int, anchor: Int) = LayoutParams(
        width, height, LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL or LayoutParams.FLAG_SECURE,
        PixelFormat.TRANSLUCENT
    ).apply {
        title = name
        gravity = anchor
        layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_NEVER
        if (Build.VERSION.SDK_INT >= 30) {
            setFitInsetsTypes(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        }
    }

    fun hide() {
        val old = current ?: return
        current = null
        try {
            manager?.removeViewImmediate(old)
        } catch (_: RuntimeException) {
            // The accessibility connection can disappear while a window is attached.
            old.visibility = View.GONE
        }
    }

    private inline fun show(create: () -> Pair<View, LayoutParams>): Boolean {
        hide()
        return try {
            val (view, layout) = create()
            current = view
            checkNotNull(manager).addView(view, layout)
            true
        } catch (_: RuntimeException) {
            hide()
            false
        }
    }

    private fun shape(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun ripple(base: GradientDrawable) =
        RippleDrawable(ColorStateList.valueOf(0x44FFFFFF), base, null)

    fun bubble(): Boolean = show {
        val area = workArea()
        val size = dp(56)
        val layout = params("OSKV bubble", size, size, Gravity.TOP or Gravity.START)
        val margin = dp(10)
        val maxX = (area.x - size - margin).coerceAtLeast(margin)
        val maxY = (area.y - size - dp(24)).coerceAtLeast(margin)
        fun move(x: Int, y: Int) {
            layout.x = x.coerceIn(margin, maxX)
            layout.y = y.coerceIn(margin, maxY)
            position = Point(layout.x, layout.y)
        }
        move(position?.x ?: maxX, position?.y ?: (maxY * 0.62f).roundToInt())

        val mic = object : View(theme) {
            private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = mint }
            private val slop = ViewConfiguration.get(context).scaledTouchSlop
            private var startX = 0f
            private var startY = 0f
            private var originX = 0
            private var originY = 0
            private var moving = false

            override fun onDraw(canvas: Canvas) {
                val save = canvas.save()
                canvas.scale(width / 56f, height / 56f)
                ink.style = Paint.Style.FILL
                canvas.drawRoundRect(22f, 11f, 34f, 32f, 6f, 6f, ink)
                ink.style = Paint.Style.STROKE
                ink.strokeWidth = 2.8f
                ink.strokeCap = Paint.Cap.ROUND
                canvas.drawArc(17f, 15f, 39f, 37f, 0f, 180f, false, ink)
                canvas.drawLine(28f, 37f, 28f, 43f, ink)
                canvas.drawLine(22f, 43f, 34f, 43f, ink)
                canvas.restoreToCount(save)
            }

            override fun performClick(): Boolean = super.performClick()

            // Framework View.onTouchEvent calls performClick. Only drags are consumed here.
            @android.annotation.SuppressLint("ClickableViewAccessibility")
            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (current !== this) return false
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    startX = event.rawX
                    startY = event.rawY
                    originX = layout.x
                    originY = layout.y
                    moving = false
                } else if (event.actionMasked == MotionEvent.ACTION_MOVE) {
                    val dx = event.rawX - startX
                    val dy = event.rawY - startY
                    if (!moving && (abs(dx) > slop || abs(dy) > slop)) {
                        moving = true
                        // Cancel the framework's pending click and long press before dragging.
                        val cancel = MotionEvent.obtain(event)
                        cancel.action = MotionEvent.ACTION_CANCEL
                        super.onTouchEvent(cancel)
                        cancel.recycle()
                    }
                    if (moving) {
                        move(originX + dx.roundToInt(), originY + dy.roundToInt())
                        try {
                            manager?.updateViewLayout(this, layout)
                        } catch (_: RuntimeException) {
                            hide()
                        }
                    }
                }
                return moving || super.onTouchEvent(event)
            }
        }.apply {
            background = ripple(shape(navy, 28).apply { setStroke(dp(2), mint) })
            contentDescription = service.getString(R.string.overlay_speak)
            filterTouchesWhenObscured = true
            setOnClickListener { if (current === this) onSpeak(false) }
            setOnLongClickListener {
                if (current === this) onSpeak(true)
                true
            }
        }
        mic to layout
    }

    fun review(
        title: String, detail: String, onApprove: () -> Unit, onCancel: () -> Unit,
        voice: Boolean, directCall: Boolean
    ): Boolean = show {
        val area = workArea()
        val layout = params(
            "OSKV review", minOf(area.x, dp(520)), WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        )
        val card = LinearLayout(theme).apply {
            orientation = LinearLayout.VERTICAL
            background = shape(navy, 20).apply { setStroke(dp(1), Color.parseColor("#365767")) }
            filterTouchesWhenObscured = true
        }
        val text = LinearLayout(theme).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(2))
        }
        fun line(value: String, size: Float, color: Int, bold: Boolean, top: Int) {
            text.addView(TextView(theme).apply {
                this.text = value
                textSize = size
                setTextColor(color)
                setPadding(0, dp(top), 0, 0)
                if (bold) typeface = Typeface.DEFAULT_BOLD
            }, MATCH_PARENT, WRAP_CONTENT)
        }
        val heading = if (voice) R.string.hf_heading else R.string.overlay_heading
        line(service.getString(heading), 14f, mint, true, 0)
        line(title, 21f, white, true, 10)
        line(detail, 16f, white, false, 6)
        val rowHeight = dp(84)
        val maxBody = minOf(dp(300), (area.y - rowHeight - dp(24)).coerceAtLeast(dp(48)))
        val scroll = object : ScrollView(theme) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(maxBody, MeasureSpec.AT_MOST))
            }
        }
        scroll.addView(text, MATCH_PARENT, WRAP_CONTENT)
        card.addView(scroll, MATCH_PARENT, WRAP_CONTENT)
        val buttons = LinearLayout(theme).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        var decided = false
        fun choice(label: Int, primary: Boolean, callback: () -> Unit) {
            val button = Button(theme).apply {
                setText(label)
                isAllCaps = false
                textSize = 16f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (primary) navy else white)
                setPadding(dp(4), 0, dp(4), 0)
                background = ripple(shape(if (primary) mint else Color.parseColor("#30465C"), 14))
                filterTouchesWhenObscured = true
                setOnClickListener {
                    if (!decided && current === card && isAttachedToWindow) {
                        decided = true
                        callback()
                    }
                }
            }
            buttons.addView(button, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply {
                setMargins(dp(10), dp(16), dp(10), dp(16))
            })
        }
        choice(R.string.overlay_cancel, false, onCancel)
        choice(if (directCall) R.string.overlay_call else R.string.overlay_approve, true, onApprove)
        card.addView(buttons, MATCH_PARENT, rowHeight)
        card to layout
    }
}
