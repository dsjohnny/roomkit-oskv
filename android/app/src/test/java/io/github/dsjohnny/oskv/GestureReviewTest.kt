package io.github.dsjohnny.oskv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureReviewTest {
    private val review = GestureReview()

    @Test
    fun approvalIsSingleUseInBothLanguages() {
        for (target in listOf("Save as PDF", "Enregistrer au format PDF")) {
            val id = review.propose(target, 100L)
            assertEquals(ReviewResult.APPROVED, review.approve(id, target, 30_099L))
            assertEquals(ReviewResult.MISSING, review.approve(id, target, 30_099L))
        }
    }

    @Test
    fun expiresExactlyAtThirtySecondsAndStaysExpired() {
        val id = review.propose("Print", 100L)
        assertEquals(ReviewResult.EXPIRED, review.approve(id, "Print", 30_100L))
        assertEquals(ReviewResult.MISSING, review.approve(id, "Print", 30_101L))
    }

    @Test
    fun negativeOrReversedTimesFailClosed() {
        for ((start, end) in listOf(-1L to 0L, 0L to -1L, 100L to 99L, Long.MIN_VALUE to Long.MAX_VALUE)) {
            val id = review.propose("Print", start)
            assertEquals(ReviewResult.EXPIRED, review.approve(id, "Print", end))
            assertEquals(ReviewResult.MISSING, review.approve(id, "Print", 101L))
        }
    }

    @Test
    fun elapsedTimeDoesNotOverflowAtLargeClockValues() {
        val id = review.propose("Print", Long.MAX_VALUE - 10L)
        assertEquals(ReviewResult.APPROVED, review.approve(id, "Print", Long.MAX_VALUE))
    }

    @Test
    fun targetChangesConsumeApprovalEvenIfTheOriginalTargetReturns() {
        for (other in listOf("Delete", "ÉDITER", "Editer", "Éditer ")) {
            val id = review.propose("Éditer", 0L)
            assertEquals(ReviewResult.STALE, review.approve(id, other, 1L))
            assertEquals(ReviewResult.MISSING, review.approve(id, "Éditer", 2L))
        }
    }

    @Test
    fun replacementSurvivesOldCallbackForTheSameTarget() {
        val old = review.propose("Print", 0L)
        val replacement = review.propose("Print", 1L)
        assertTrue(replacement > old)
        assertEquals(ReviewResult.STALE, review.approve(old, "Print", 30_000L))
        assertEquals(ReviewResult.APPROVED, review.approve(replacement, "Print", 30_000L))
    }

    @Test
    fun cancellationIsIdempotentAndDoesNotRecycleIds() {
        assertEquals(ReviewResult.MISSING, review.approve(0L, "Print", 0L))
        val old = review.propose("Print", 0L)
        review.cancel()
        review.cancel()
        assertEquals(ReviewResult.MISSING, review.approve(old, "Print", 0L))
        val next = review.propose("Print", 0L)
        assertTrue(next > old)
        assertEquals(ReviewResult.STALE, review.approve(old, "Print", 0L))
        assertEquals(ReviewResult.APPROVED, review.approve(next, "Print", 0L))
    }

    @Test
    fun recreatingTheUiDoesNotRecycleIds() {
        val old = review.propose("Print", 1L)
        val recreated = GestureReview()
        val next = recreated.propose("Print", 1L)
        assertTrue(next > old)
        assertEquals(ReviewResult.STALE, recreated.approve(old, "Print", 1L))
        assertEquals(ReviewResult.APPROVED, recreated.approve(next, "Print", 1L))
    }
}
