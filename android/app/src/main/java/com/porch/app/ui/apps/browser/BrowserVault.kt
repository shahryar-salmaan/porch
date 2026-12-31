package com.porch.app.ui.apps.browser

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What the server has of one thing: its number, and how it was then. */
@Serializable internal data class Known(val rev: Long, val base: String)
/** Another phone of yours, and what is open there. */
@Serializable internal data class OtherPhone(val id: String, val name: String, val tabs: List<SavedTab> = emptyList(), val at: Long = 0)
@Serializable internal data class SyncState(
    val keyId: String, val key: String, val device: String, val after: Long = 0, val known: Map<String, Known> = emptyMap(),
    val others: List<OtherPhone> = emptyList(),
    /** What pages wrote down on another phone, waiting for that page to be opened here. */
    val locals: Map<String, Map<String, String>> = emptyMap(),
)
@Serializable internal data class VaultKept(val logins: List<Login> = emptyList(), val never: List<String> = emptyList(), val sync: SyncState? = null)

/** Passwords and the key: one file, locked with a key that lives in the phone's own safe (Android Keystore) and can't be taken out. */
internal class BrowserVault private constructor(private val file: AtomicFile) {
    var kept by mutableStateOf(VaultKept()); private set
    @Volatile private var closed = false
    private val writing = Mutex()

    fun change(how: (VaultKept) -> VaultKept) { kept = how(kept); scope.launch { write() } }
    private suspend fun write() = writing.withLock {
        if (closed) return@withLock
        val out = runCatching {
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, phoneKey()) }
            c.iv + c.doFinal(json.encodeToString(VaultKept.serializer(), kept).toByteArray())
        }.getOrNull() ?: return@withLock   // a phone whose safe doesn't work: never written down unlocked
        file.baseFile.parentFile?.mkdirs()
        val to = runCatching { file.startWrite() }.getOrNull() ?: return@withLock
        runCatching { to.write(out) }.onSuccess { file.finishWrite(to) }.onFailure { file.failWrite(to) }
    }
    private fun close() { closed = true; kept = VaultKept(); scope.launch { writing.withLock { file.delete() } } }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val open = mutableMapOf<String, BrowserVault>()
        private const val NAME = "porch-browser"
        private fun phoneKey(): SecretKey {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (ks.getKey(NAME, null) as? SecretKey)?.let { return it }
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                init(KeyGenParameterSpec.Builder(NAME, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
            }.generateKey()
        }
        private fun place(c: Context, profile: String) = AtomicFile(File(File(c.noBackupFilesDir, "browser"), profile.filter { it.isLetterOrDigit() || it == '-' } + ".safe"))

        fun of(c: Context, profile: String): BrowserVault = synchronized(open) { open.getOrPut(profile) {
            BrowserVault(place(c, profile)).also { v -> if (v.file.baseFile.exists()) runCatching {
                val b = v.file.readFully()
                val plain = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, phoneKey(), GCMParameterSpec(128, b, 0, 12)) }.doFinal(b, 12, b.size - 12)
                v.kept = json.decodeFromString(VaultKept.serializer(), plain.decodeToString())
            } }
        } }
        fun clear(c: Context, profiles: List<String>) = synchronized(open) { profiles.forEach { p -> open.remove(p)?.close() ?: scope.launch { place(c, p).delete() } } }
    }
}
