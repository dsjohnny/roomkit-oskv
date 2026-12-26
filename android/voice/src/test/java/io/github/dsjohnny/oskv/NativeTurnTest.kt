package io.github.dsjohnny.oskv

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeTurnTest {
    @Test
    fun rustBridgeRejectsChangedObservationsAndReplays() {
        NativeTurn.begin(1)
        assertFalse(NativeTurn.claim(1, 1, 5, 6))
        assertTrue(NativeTurn.claim(1, 1, 6, 6))
        assertFalse(NativeTurn.claim(1, 1, 7, 7))
        assertFalse(NativeTurn.claim(1, 2, 6, 6))
        NativeTurn.begin(2)
        assertFalse(NativeTurn.claim(1, 2, 7, 7))
        assertTrue(NativeTurn.claim(2, 2, 7, 7))
        NativeTurn.begin(0)
        assertFalse(NativeTurn.claim(2, 3, 8, 8))
    }
}
