package ai.nexus.app.util

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import ai.nexus.core.memory.MemoryStorage
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.KeyStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Memory, tasks and skills are stored encrypted (AES-256-GCM with a key held in the Android Keystore, never
 * exported). Old plain files are migrated on the next save.
 *
 * What can go wrong, and what happens:
 *  - Two files saved at once on first run would each create "the" key, the second replacing the first and
 *    making the first file unreadable forever → the key is created under one lock, and never replaced
 *    while the Keystore still lists it.
 *  - The Keystore is briefly busy (common right after boot) → decrypt/encrypt are retried.
 *  - The file is damaged on disk → the backup (refreshed at most every 10 minutes) is used instead.
 *  - Nothing can be read → read() throws, the caller keeps a copy aside ([keepAside]) and starts fresh;
 *    the unreadable file is never silently overwritten.
 *  - Power cut mid-save → the new file is written next to the old one, synced to disk, then swapped in.
 *  - Phone storage full → the save is skipped (the data stays in memory) instead of crashing Jarvis;
 *    the next save tries again. [lastError] says why for Diagnostics.
 */
class EncryptedStorage(private val file: File, private val alias: String = "nexus_data_key") : MemoryStorage {
    private val bak = File(file.path + ".bak")
    private val tmp = File(file.path + ".tmp")

    /** The current file is known good (we read or wrote it), so it may be copied over the backup. */
    @Volatile private var mainGood = false

    @Volatile var lastError: String? = null
        private set

    override fun read(): String? {
        if (!file.exists()) {
            // A save swaps files atomically, so this shouldn't happen; if it ever does, the backup beats nothing.
            if (!bak.exists()) return null
            return decrypt(bak.readText()).also { lastError = "The saved file was missing; restored the backup." }
        }
        val raw = file.readText()
        if (!raw.startsWith(PREFIX)) { mainGood = true; return raw } // legacy plain JSON: encrypted on next save
        val main = runCatching { decrypt(raw) }
        main.getOrNull()?.let { mainGood = true; return it }
        val fromBak = if (bak.exists()) runCatching { decrypt(bak.readText()) }.getOrNull() else null
        if (fromBak != null) {
            keepAside("damaged; restored the backup")
            lastError = "The saved file was damaged; restored the backup from up to 10 minutes earlier."
            return fromBak
        }
        throw IOException("couldn't unlock the saved file (${main.exceptionOrNull()?.javaClass?.simpleName}: ${main.exceptionOrNull()?.message})")
    }

    override fun write(data: String) {
        try {
            val enc = encrypt(data)
            file.parentFile?.mkdirs()
            FileOutputStream(tmp).use { it.write(enc.toByteArray(Charsets.US_ASCII)); it.fd.sync() }
            if (mainGood && file.exists() && System.currentTimeMillis() - bak.lastModified() > BACKUP_EVERY_MS) {
                runCatching { file.copyTo(bak, overwrite = true) }
            }
            if (!tmp.renameTo(file)) { file.writeText(enc); tmp.delete() }
            mainGood = true
            lastError = null
        } catch (e: Exception) {
            lastError = "Couldn't save (${e.message ?: e.javaClass.simpleName}); will try again on the next change."
            runCatching { tmp.delete() }
        }
    }

    override fun keepAside(reason: String) {
        runCatching {
            if (!file.exists()) return
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            file.copyTo(File(file.path + ".unreadable-" + stamp), overwrite = true)
            file.parentFile?.listFiles { f -> f.name.startsWith(file.name + ".unreadable-") }
                ?.sortedByDescending { it.name }?.drop(3)?.forEach { it.delete() }
            mainGood = false
        }
    }

    private fun decrypt(raw: String): String {
        val bytes = Base64.decode(raw.removePrefix(PREFIX).trim(), Base64.NO_WRAP)
        if (bytes.size <= 12 + 16) throw IOException("the saved file is cut short")
        var last: Exception? = null
        repeat(3) { attempt ->
            try {
                val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(alias), GCMParameterSpec(128, bytes, 0, 12)) }
                return String(c.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)
            } catch (e: AEADBadTagException) {
                throw e // wrong key or damaged bytes: trying again won't change that
            } catch (e: Exception) {
                last = e
                if (attempt < 2) Thread.sleep(150)
            }
        }
        throw last ?: IOException("couldn't decrypt")
    }

    private fun encrypt(data: String): String {
        var last: Exception? = null
        repeat(2) { attempt ->
            try {
                val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key(alias)) }
                val out = c.iv + c.doFinal(data.toByteArray(Charsets.UTF_8))
                return PREFIX + Base64.encodeToString(out, Base64.NO_WRAP)
            } catch (e: Exception) {
                last = e
                if (attempt == 0) Thread.sleep(150)
            }
        }
        throw last ?: IOException("couldn't encrypt")
    }

    companion object {
        private const val PREFIX = "NXE1:"
        private const val BACKUP_EVERY_MS = 10 * 60_000L
        private val keys = HashMap<String, SecretKey>()

        @Synchronized
        private fun key(alias: String): SecretKey {
            keys[alias]?.let { return it }
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (ks.getKey(alias, null) as? SecretKey)?.let { keys[alias] = it; return it }
            // Listed but not handed over: a Keystore hiccup. Creating a new key here would lock the old files forever.
            if (ks.containsAlias(alias)) throw IOException("the Keystore didn't hand over the key; will retry")
            val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            gen.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
            return gen.generateKey().also { keys[alias] = it }
        }
    }
}
