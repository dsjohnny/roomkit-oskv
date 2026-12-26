package io.github.dsjohnny.oskv

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.util.concurrent.atomic.AtomicLong

/** All calls are on the main thread. A stopped activity cannot complete the next request. */
internal object VoiceSession {
    private val main = Handler(Looper.getMainLooper())
    private val serial = AtomicLong(SystemClock.elapsedRealtimeNanos().coerceAtLeast(1L))
    private data class Input(val id: Long, val answer: (String?) -> Unit)
    private var current: Input? = null
    private val timeout = Runnable { current?.let { cancel(it.id) } }

    fun nextTurn(): Long = serial.incrementAndGet()

    fun start(answer: (String?) -> Unit): Long {
        clear()
        val id = nextTurn()
        current = Input(id, answer)
        main.postDelayed(timeout, 80_000L)
        return id
    }

    fun clear() {
        main.removeCallbacks(timeout)
        current = null
    }

    fun deliver(id: Long, text: String) = finish(id, text)
    fun cancel(id: Long) = finish(id, null)

    private fun finish(id: Long, text: String?) {
        val pending = current?.takeIf { it.id == id } ?: return
        clear()
        pending.answer(text)
    }
}
