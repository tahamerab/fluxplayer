package io.github.tahamerab.fluxplayer.vault

import android.content.Context
import android.net.Uri
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

@Serializable
data class VaultItem(val id: String, val name: String, val storedName: String, val addedAt: Long)

/**
 * Private vault: media copied into app-private storage (invisible to MediaStore),
 * protected by a salted SHA-256 PIN and/or biometrics.
 */
class VaultManager(private val context: Context) {
    private val prefs = context.getSharedPreferences("flux_vault", Context.MODE_PRIVATE)
    private val vaultDir = File(context.filesDir, "vault").apply { mkdirs() }
    private val indexFile = File(vaultDir, "index.json")
    private val json = Json { ignoreUnknownKeys = true }

    fun isPinSet(): Boolean = prefs.contains("pin_hash")

    fun setPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit()
            .putString("pin_salt", Base64.getEncoder().encodeToString(salt))
            .putString("pin_hash", hash(pin, salt))
            .apply()
    }

    fun verifyPin(pin: String): Boolean {
        val saltB64 = prefs.getString("pin_salt", null) ?: return false
        val expected = prefs.getString("pin_hash", null) ?: return false
        val actual = hash(pin, Base64.getDecoder().decode(saltB64))
        return MessageDigest.isEqual(expected.toByteArray(), actual.toByteArray())
    }

    private fun hash(pin: String, salt: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt); digest.update(pin.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(digest.digest())
    }

    fun items(): List<VaultItem> = runCatching {
        if (indexFile.exists()) json.decodeFromString<List<VaultItem>>(indexFile.readText()) else emptyList()
    }.getOrDefault(emptyList())

    private fun saveItems(items: List<VaultItem>) {
        indexFile.writeText(json.encodeToString(items))
    }

    fun importUri(uri: Uri, displayName: String): VaultItem? = runCatching {
        val id = System.currentTimeMillis().toString(36) + "_" + (0..9999).random()
        val stored = File(vaultDir, "$id.dat")
        context.contentResolver.openInputStream(uri)?.use { input ->
            stored.outputStream().use { input.copyTo(it) }
        } ?: return null
        val item = VaultItem(id, displayName, stored.name, System.currentTimeMillis())
        saveItems(items() + item)
        item
    }.getOrNull()

    /** Copy a real file (library path) into the vault. */
    fun importFile(path: String, displayName: String): VaultItem? = runCatching {
        val src = File(path)
        if (!src.canRead()) return null
        val id = System.currentTimeMillis().toString(36) + "_" + (0..9999).random()
        val stored = File(vaultDir, "$id.dat")
        src.inputStream().use { input -> stored.outputStream().use { input.copyTo(it) } }
        val item = VaultItem(id, displayName, stored.name, System.currentTimeMillis())
        saveItems(items() + item)
        item
    }.getOrNull()

    // ---- PIN recovery (security question, Part B) ----
    fun hasRecovery(): Boolean = prefs.contains("recovery_q")

    fun recoveryQuestion(): String? = prefs.getString("recovery_q", null)

    fun setRecovery(question: String, answer: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit()
            .putString("recovery_q", question)
            .putString("recovery_salt", Base64.getEncoder().encodeToString(salt))
            .putString("recovery_hash", hash(answer.trim().lowercase(), salt))
            .apply()
    }

    fun verifyRecovery(answer: String): Boolean {
        val saltB64 = prefs.getString("recovery_salt", null) ?: return false
        val expected = prefs.getString("recovery_hash", null) ?: return false
        val actual = hash(answer.trim().lowercase(), Base64.getDecoder().decode(saltB64))
        return MessageDigest.isEqual(expected.toByteArray(), actual.toByteArray())
    }

    fun fileFor(item: VaultItem): File = File(vaultDir, item.storedName)

    fun delete(item: VaultItem) {
        fileFor(item).delete()
        saveItems(items().filterNot { it.id == item.id })
    }
}
