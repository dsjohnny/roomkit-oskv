package io.github.dsjohnny.oskv

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class VoiceContact(val alias: String, val number: String, val directCall: Boolean = false) {
    override fun toString() = "VoiceContact(redacted)"
}

/** One canonical entry per spoken name and phone number. Never merge or overwrite on a collision. */
internal object ContactBook {
    private const val LIMIT = 50
    private val dialable = Regex("""\+?[0-9]+(?:[ .-][0-9]+)*""")
    private val domain = "oskv.voice.contacts/v1".toByteArray()

    fun number(raw: String): String? {
        if (raw.length !in 1..64 || !dialable.matches(raw)) return null
        return normalizePhoneNumber(raw)
    }

    fun alias(raw: String): String? {
        if (raw.length !in 1..48 || !validDisplayText(raw)) return null
        return raw.trim(' ').takeIf { communicationAlias(it) != null }
    }

    fun lookup(entries: List<VoiceContact>, name: String): VoiceContact? {
        val key = communicationAlias(name) ?: return null
        return entries.singleOrNull { communicationAlias(it.alias) == key }
    }

    private fun valid(entries: List<VoiceContact>): Boolean {
        if (entries.size > LIMIT) return false
        val names = mutableSetOf<String>()
        val phones = mutableSetOf<String>()
        for (entry in entries) {
            if (alias(entry.alias) != entry.alias || number(entry.number) != entry.number ||
                !names.add(communicationAlias(entry.alias) ?: return false) ||
                !phones.add(phoneNumberKey(entry.number) ?: return false)
            ) return false
        }
        return true
    }

    fun replace(entries: List<VoiceContact>, old: VoiceContact?, new: VoiceContact?): List<VoiceContact>? {
        if (old == null && new == null) return null
        val result = entries.toMutableList()
        if (old != null && !result.remove(old)) return null
        if (new != null) result.add(new)
        return result.takeIf(::valid)
    }

    // Only the fresh 12-byte IV and authenticated ciphertext are persisted. The key stays in AndroidKeyStore.
    fun seal(entries: List<VoiceContact>, key: SecretKey): ByteArray {
        require(valid(entries))
        val buffer = ByteArrayOutputStream()
        DataOutputStream(buffer).use { output ->
            output.writeInt(entries.size)
            for (entry in entries) {
                output.writeUTF(entry.alias)
                output.writeUTF(entry.number)
                output.writeBoolean(entry.directCall)
            }
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(domain)
        val iv = cipher.iv
        require(iv.size == 12)
        return iv + cipher.doFinal(buffer.toByteArray())
    }

    fun open(bytes: ByteArray, key: SecretKey): List<VoiceContact> {
        require(bytes.size in 32..16_384)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(domain)
        val data = cipher.doFinal(bytes, 12, bytes.size - 12)
        return DataInputStream(data.inputStream()).use { input ->
            val count = input.readInt()
            require(count in 0..LIMIT)
            val entries = List(count) {
                val name = input.readUTF()
                val phone = input.readUTF()
                val direct = input.readUnsignedByte()
                require(direct in 0..1)
                VoiceContact(name, phone, direct == 1)
            }
            require(input.read() == -1 && valid(entries))
            entries
        }
    }
}

/** All screens and the dispatcher share a process. Serialize read-modify-write across instances. */
internal class VoiceContacts(context: Context) {
    companion object {
        private val lock = Any()
        private const val KEY = "oskv.voice.contacts.v1"
    }

    private val file = AtomicFile(File(context.noBackupFilesDir, "voice-contacts.v1"))

    private fun key(create: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(KEY, null)
        if (existing != null) return existing as SecretKey
        // Never silently re-key an unreadable address book.
        check(create)
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun read(): List<VoiceContact> {
        // Older AtomicFile versions can have a backup pending recovery after process death.
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return emptyList()
        val bytes = file.openRead().use { stream ->
            val size = stream.channel.size()
            require(size in 32L..16_384L)
            ByteArray(size.toInt()).also { DataInputStream(stream).readFully(it) }
        }
        return ContactBook.open(bytes, key(create = false))
    }

    fun all(): List<VoiceContact>? = synchronized(lock) {
        try {
            read()
        } catch (_: Exception) {
            null
        }
    }

    fun find(alias: String): VoiceContact? = all()?.let { ContactBook.lookup(it, alias) }

    /** Null denotes a stale, duplicate or invalid edit. Storage errors propagate to the UI only. */
    fun replace(old: VoiceContact?, new: VoiceContact?): List<VoiceContact>? = synchronized(lock) {
        val current = read()
        val updated = ContactBook.replace(current, old, new) ?: return@synchronized null
        val bytes = ContactBook.seal(updated, key(create = current.isEmpty()))
        val out = file.startWrite()
        try {
            out.write(bytes)
            file.finishWrite(out)
        } catch (failure: Exception) {
            file.failWrite(out)
            throw failure
        }
        check(read() == updated)
        updated
    }
}
