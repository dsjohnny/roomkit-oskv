package io.github.dsjohnny.oskv

import android.content.Context
import java.io.File
import java.security.MessageDigest

/** Only loaded for RoomKit mode. Vosk does not depend on these shared libraries. */
internal object NativeWake {
    init {
        System.loadLibrary("onnxruntime")
        System.loadLibrary("sherpa-onnx-c-api")
        System.loadLibrary("oskv_wake")
    }

    external fun open(directory: String, scratch: String, phrases: String, sensitivity: String): Long
    external fun feed(session: Long, samples: ShortArray, length: Int): Int
    external fun clear(session: Long, close: Boolean): Boolean
}

/** All calls including construction and destruction live on the serialized audio worker. */
internal class RoomKitWake(context: Context, phrases: List<String>, sensitivity: String) : AutoCloseable {
    private var session: Long

    init {
        require(phrases.size in 1..2 && phrases.none { it.any(Char::isISOControl) })
        val directory = install(context)
        session = NativeWake.open(
            directory.absolutePath, context.cacheDir.absolutePath, phrases.joinToString("\n"), sensitivity
        )
        check(session > 0) { "RoomKit detector initialization failed" }
    }

    fun process(samples: ShortArray, length: Int): Boolean {
        require(length in 1..minOf(samples.size, 1600))
        check(session > 0)
        return when (NativeWake.feed(session, samples, length)) {
            0 -> false
            1 -> true
            else -> error("RoomKit audio processing failed")
        }
    }

    fun reset() {
        check(session > 0 && NativeWake.clear(session, false))
    }

    override fun close() {
        val token = session
        session = 0
        if (token > 0) NativeWake.clear(token, true)
    }

    companion object {
        // These are the four files pinned by the upstream detector's Kroko preset.
        private val files = mapOf(
            "encoder.onnx" to "e02facae1daf6f1f13da67ea3ace7c722516d0868d1768d78c0580bc22cc0c5b",
            "decoder.onnx" to "6aed547570e3ab5afc05429a017cedd3a056c16df3baa5703f02461cefa25bac",
            "joiner.onnx" to "a51eec759bcdcaae2614686fa2a8b57417b2d420dd55a5a5558b388d35a9b2b6",
            "tokens.txt" to "fedfb9c844bfb2bf14171f8184863e3d617b815a8667bdd9fc9a3149fde73298"
        )

        private fun valid(file: File, expected: String): Boolean {
            if (!file.isFile) return false
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            return digest.digest().contentEquals(expected.chunked(2).map { it.toInt(16).toByte() }.toByteArray())
        }

        @Synchronized
        private fun install(context: Context): File {
            val root = File(context.noBackupFilesDir, "kroko-fr-2025-08-06")
            check(root.isDirectory || root.mkdirs())
            for ((name, hash) in files) {
                val target = File(root, name)
                if (valid(target, hash)) continue
                val stage = File(root, "$name.partial")
                try {
                    context.assets.open("kroko/$name").use { source ->
                        stage.outputStream().use { output -> source.copyTo(output, 64 * 1024) }
                    }
                    check(valid(stage, hash) && stage.renameTo(target))
                } finally {
                    stage.delete()
                }
            }
            return root
        }
    }
}
