package app.cudbox.android.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import kotlinx.serialization.encodeToString
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Credentials and catalog metadata never leave the app's no-backup directory. */
class SecureStore(context: Context) {
    private val directory = File(context.noBackupFilesDir, "vault").apply { mkdirs() }
    private val keyAlias = "cudbox.vault.v1"

    @Synchronized
    fun session(): AuthSession? = read("session")?.let {
        runCatching { AppJson.decodeFromString<AuthSession>(it) }.getOrNull()
    }

    @Synchronized
    fun saveSession(session: AuthSession) = write("session", AppJson.encodeToString(session))

    @Synchronized
    fun catalog(session: AuthSession): CatalogSnapshot? = read("catalog")?.let {
        runCatching { AppJson.decodeFromString<CatalogSnapshot>(it) }.getOrNull()
    }?.takeIf { it.userId == session.userId && it.workspaceId == session.workspaceId }

    @Synchronized
    fun saveCatalog(snapshot: CatalogSnapshot, generation: String) {
        val active = session()
        if (active?.generation == generation && active.userId == snapshot.userId && active.workspaceId == snapshot.workspaceId) {
            write("catalog", AppJson.encodeToString(snapshot))
        }
    }

    @Synchronized
    fun clear() {
        AtomicFile(File(directory, "session")).delete()
        AtomicFile(File(directory, "catalog")).delete()
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).build())
        }.generateKey()
    }

    private fun write(name: String, text: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val encrypted = cipher.doFinal(text.toByteArray(Charsets.UTF_8))
        val file = AtomicFile(File(directory, name))
        val stream = file.startWrite()
        try {
            stream.write(byteArrayOf(1, cipher.iv.size.toByte()))
            stream.write(cipher.iv)
            stream.write(encrypted)
            file.finishWrite(stream)
        } catch (error: Throwable) {
            file.failWrite(stream)
            throw error
        }
    }

    private fun read(name: String): String? {
        val file = AtomicFile(File(directory, name))
        if (!file.baseFile.exists()) return null
        return try {
            val bytes = file.readFully()
            require(bytes.size >= 30 && bytes[0] == 1.toByte() && bytes[1] == 12.toByte())
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(2, 14)))
            }
            String(cipher.doFinal(bytes.copyOfRange(14, bytes.size)), Charsets.UTF_8)
        } catch (_: Exception) {
            // A restored ciphertext without its Keystore key is never a session.
            file.delete()
            null
        }
    }
}
