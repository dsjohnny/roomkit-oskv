package io.github.dsjohnny.oskv

import android.media.AudioManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaActionsTest {
    @Test fun leavesCallsRingtonesAndUnknownAudioModesAlone() {
        for (action in MediaAction.entries) {
            for (mode in listOf(AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION,
                AudioManager.MODE_RINGTONE, AudioManager.MODE_INVALID)) {
                assertFalse(MediaActions.available(action, mode, fixedVolume = false))
            }
            assertTrue(MediaActions.available(action, AudioManager.MODE_NORMAL, fixedVolume = false))
        }
    }

    @Test fun fixedOutputBlocksVolumeButNotPlayOrPause() {
        fun allowed(action: MediaAction) = MediaActions.available(action, AudioManager.MODE_NORMAL, true)
        assertFalse(allowed(MediaAction.VOLUME_UP))
        assertFalse(allowed(MediaAction.VOLUME_DOWN))
        assertTrue(allowed(MediaAction.PAUSE))
        assertTrue(allowed(MediaAction.RESUME))
    }
}
