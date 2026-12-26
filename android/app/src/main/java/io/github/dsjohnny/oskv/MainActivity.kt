package io.github.dsjohnny.oskv

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

/** A self-contained sketch. The only possible effect is a star in this activity. */
class MainActivity : Activity() {
    private val review = GestureReview()
    private var target = R.string.note_one
    private var waiting = false
    private var deadline = 0L
    private var status = R.string.ready
    private lateinit var card: LinearLayout
    private lateinit var actions: LinearLayout
    private lateinit var message: TextView
    private lateinit var countdown: TextView
    private lateinit var progress: ProgressBar

    private val ink = Color.parseColor("#101A24")
    private val mint = Color.parseColor("#70E5D2")
    private val muted = Color.parseColor("#B6C7D9")
    private val slate = Color.parseColor("#253548")

    private val tick = object : Runnable {
        override fun run() {
            if (!waiting) return
            val left = deadline - SystemClock.elapsedRealtime()
            if (left <= 0) {
                finishReview(R.string.expired)
                return
            }
            countdown.text = getString(R.string.remaining, (left + 999) / 1000)
            progress.progress = left.toInt()
            countdown.postDelayed(this, minOf(1000L, left))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this)
        scroll.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                )
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            }
            insets
        }
        val content = column().apply { setPadding(dp(22), dp(24), dp(22), dp(24)) }
        val width = minOf(resources.displayMetrics.widthPixels, dp(520))
        scroll.addView(content, FrameLayout.LayoutParams(width, WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, dp(46), dp(46))
        val brand = column().apply { setPadding(dp(12), 0, 0, 0) }
        brand.add(label(20, Color.WHITE, true).apply { setText(R.string.branding) })
        brand.add(label(14, muted).apply { setText(R.string.subtitle) })
        header.addView(brand)
        content.add(header)
        content.add(label(29, Color.WHITE, true).apply {
            setText(R.string.heading)
            isAccessibilityHeading = true
        }, 24)
        content.add(label(16, muted).apply { setText(R.string.instruction) }, 6)
        card = column().apply {
            background = rounded(Color.parseColor("#192636"), 20)
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
        content.add(card, 20)
        message = label(18, Color.WHITE, true).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        content.add(message, 22)
        countdown = label(14, mint)
        content.add(countdown, 8)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = GestureReview.TIMEOUT_MS.toInt()
            progressTintList = ColorStateList.valueOf(mint)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        content.add(progress, 4)
        actions = column()
        content.add(actions, 6)
        content.add(label(14, muted).apply { setText(R.string.privacy) }, 20)
        setContentView(scroll)
        val interrupted = savedInstanceState?.getBoolean("interrupted") == true
        finishReview(if (interrupted) R.string.cancelled else R.string.ready)
    }

    private fun propose() {
        val now = SystemClock.elapsedRealtime()
        val id = review.propose(target.toString(), now)
        waiting = true
        deadline = now + GestureReview.TIMEOUT_MS
        message.text = getString(R.string.prompt, getString(target))
        countdown.visibility = View.VISIBLE
        progress.visibility = View.VISIBLE
        actions.removeAllViews()
        actions.add(button(R.string.approve, true) {
            val result = review.approve(id, target.toString(), SystemClock.elapsedRealtime())
            finishReview(when (result) {
                ReviewResult.APPROVED -> R.string.done
                ReviewResult.STALE -> R.string.stale
                ReviewResult.EXPIRED -> R.string.expired
                ReviewResult.MISSING -> R.string.cancelled
            })
        }, 10)
        actions.add(button(R.string.cancel) { finishReview(R.string.cancelled) }, 10)
        actions.add(button(R.string.change) {
            target = if (target == R.string.note_one) R.string.note_two else R.string.note_one
            finishReview(R.string.stale)
        }, 10)
        tick.run()
    }

    private fun finishReview(result: Int) {
        review.cancel()
        waiting = false
        status = result
        countdown.removeCallbacks(tick)
        countdown.visibility = View.GONE
        progress.visibility = View.GONE
        message.setText(result)
        actions.removeAllViews()
        val saved = result == R.string.done
        drawNote(saved)
        if (saved) {
            actions.add(button(R.string.reset, true) { finishReview(R.string.ready) }, 10)
        } else {
            actions.add(button(R.string.start, true) { propose() }, 10)
        }
    }

    private fun drawNote(saved: Boolean) {
        card.removeAllViews()
        card.add(label(12, mint, true).apply { setText(R.string.preview) })
        card.add(label(21, Color.WHITE, true).apply { setText(target) }, 10)
        card.add(label(16, muted).apply {
            setText(if (target == R.string.note_one) R.string.note_one_body else R.string.note_two_body)
        }, 4)
        val state = getString(if (saved) R.string.saved else R.string.unsaved)
        card.add(label(16, if (saved) mint else muted, true).apply {
            text = getString(if (saved) R.string.starred else R.string.unstarred, state)
            contentDescription = state
        }, 14)
    }

    override fun onPause() {
        if (waiting) finishReview(R.string.cancelled)
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        // Never persist the proposal, target or approval callback.
        outState.putBoolean("interrupted", waiting || status == R.string.cancelled)
        super.onSaveInstanceState(outState)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun LinearLayout.add(child: View, space: Int = 0) {
        addView(child, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            topMargin = dp(space)
        })
    }

    private fun label(size: Int, color: Int, bold: Boolean = false) = TextView(this).apply {
        textSize = size.toFloat()
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun button(title: Int, primary: Boolean = false, action: () -> Unit) =
        Button(this).apply {
            setText(title)
            isAllCaps = false
            textSize = 16f
            minHeight = dp(52)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setTextColor(if (primary) ink else Color.WHITE)
            background = RippleDrawable(
                ColorStateList.valueOf(0x33FFFFFF), rounded(if (primary) mint else slate, 14), null
            )
            filterTouchesWhenObscured = true
            setOnClickListener {
                if (isAttachedToWindow && hasWindowFocus()) action()
            }
        }
}
