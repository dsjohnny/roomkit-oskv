package io.github.dsjohnny.oskv

import java.util.concurrent.atomic.AtomicLong

enum class ReviewResult { APPROVED, STALE, EXPIRED, MISSING }

/** One pending gesture per UI. Call on the UI thread with a monotonic millisecond clock. */
class GestureReview {
    companion object {
        const val TIMEOUT_MS = 30_000L

        // A callback from a previous Activity must never match a new proposal.
        private val lastId = AtomicLong()
    }

    private data class Proposal(val id: Long, val target: String, val createdMs: Long)

    private var pending: Proposal? = null

    fun propose(target: String, nowMs: Long): Long {
        val id = lastId.incrementAndGet()
        pending = Proposal(id, target, nowMs)
        return id
    }

    fun approve(id: Long, currentTarget: String, nowMs: Long): ReviewResult {
        val proposal = pending ?: return ReviewResult.MISSING
        if (id != proposal.id) return ReviewResult.STALE

        // Consume a matching proposal even if validation fails.
        pending = null
        if (proposal.createdMs < 0 || nowMs < proposal.createdMs ||
            nowMs - proposal.createdMs >= TIMEOUT_MS
        ) {
            return ReviewResult.EXPIRED
        }
        if (currentTarget != proposal.target) return ReviewResult.STALE
        return ReviewResult.APPROVED
    }

    fun cancel() {
        pending = null
    }
}
