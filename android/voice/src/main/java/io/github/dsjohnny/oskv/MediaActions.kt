package io.github.dsjohnny.oskv

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent

enum class MediaAction { VOLUME_UP, VOLUME_DOWN, PAUSE, RESUME }

/** Adjust one media step or ask Android to forward a non-toggle key to its current player. */
internal object MediaActions {
    fun available(action: MediaAction, mode: Int, fixedVolume: Boolean): Boolean {
        if (mode != AudioManager.MODE_NORMAL) return false
        return when (action) {
            MediaAction.VOLUME_UP, MediaAction.VOLUME_DOWN -> !fixedVolume
            MediaAction.PAUSE, MediaAction.RESUME -> true
        }
    }

    fun prepare(context: Context, command: VoiceCommand.Media): ScreenResult {
        val audio = context.getSystemService(AudioManager::class.java)
        val action = command.action
        if (audio == null || !available(action, audio.mode, audio.isVolumeFixed)) {
            return ScreenResult.Failure(context.getString(R.string.control_media_unavailable))
        }
        val label = when (action) {
            MediaAction.VOLUME_UP -> R.string.control_volume_up
            MediaAction.VOLUME_DOWN -> R.string.control_volume_down
            MediaAction.PAUSE -> R.string.control_media_pause
            MediaAction.RESUME -> R.string.control_media_resume
        }
        return ScreenResult.Ready("", context.getString(label)) {
            if (!available(action, audio.mode, audio.isVolumeFixed)) return@Ready false
            when (action) {
                MediaAction.VOLUME_UP, MediaAction.VOLUME_DOWN -> {
                    val direction = if (action == MediaAction.VOLUME_UP) AudioManager.ADJUST_RAISE
                    else AudioManager.ADJUST_LOWER
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
                }
                MediaAction.PAUSE, MediaAction.RESUME -> {
                    val key = if (action == MediaAction.PAUSE) KeyEvent.KEYCODE_MEDIA_PAUSE
                    else KeyEvent.KEYCODE_MEDIA_PLAY
                    val now = SystemClock.uptimeMillis()
                    audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, key, 0))
                    audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, key, 0))
                }
            }
            // Media key dispatch returns no acknowledgement from the receiving player.
            true
        }
    }
}
