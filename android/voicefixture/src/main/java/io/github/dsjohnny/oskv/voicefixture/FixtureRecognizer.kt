package io.github.dsjohnny.oskv.voicefixture

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.RemoteException
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/** API 31 emulator fixture. No microphone, external input or network access. */
class FixtureRecognizer : RecognitionService() {
    private val handler = Handler(Looper.getMainLooper())

    override fun onStartListening(intent: Intent, listener: Callback) {
        try {
            val callers = packageManager.getPackagesForUid(listener.callingUid).orEmpty()
            if (Build.VERSION.SDK_INT != 31 || Build.HARDWARE !in setOf("ranchu", "goldfish") ||
                "io.github.dsjohnny.oskv.voice" !in callers ||
                intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE) != "fr-FR"
            ) {
                listener.error(SpeechRecognizer.ERROR_CLIENT)
                return
            }
            listener.readyForSpeech(Bundle())
            handler.postDelayed({ deliver(listener) }, 1_500L)
        } catch (_: RemoteException) {
            // The input activity was dismissed before the service became ready.
        }
    }

    private fun deliver(listener: Callback) {
        handler.removeCallbacksAndMessages(null)
        try {
            listener.results(Bundle().apply {
                putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf("Écran d’accueil"))
            })
        } catch (_: RemoteException) {
            // A disconnected client must not receive a late result on its next request.
        }
    }

    override fun onStopListening(listener: Callback) = deliver(listener)

    override fun onCancel(listener: Callback) {
        handler.removeCallbacksAndMessages(null)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
