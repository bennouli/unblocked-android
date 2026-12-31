package dev.bennouli.unblocked.platform

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import dev.bennouli.unblocked.sync.TokenStore
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keeps the token in a file that is in no backup, encrypted with a key that never leaves the Android Keystore. Whatever
 * can't be read counts as no token: then somebody signs in again.
 */
class KeystoreToken(context: Context, name: String = "session") : TokenStore {
    private val alias = "dev.bennouli.unblocked.$name"
    private val file = AtomicFile(File(context.noBackupFilesDir, "$name.token"))
    private val lock = Any()

    /** Reading and decrypting for every request would take a while. */
    private var known: String? = null
    private var isRead = false

    override var token: String?
        get() = synchronized(lock) {
            if (!isRead) {
                known = read()
                isRead = true
            }
            known
        }
        set(value) = synchronized(lock) {
            // For this run of the app it holds even if it can't be saved.
            known = value
            isRead = true
            if (value == null) file.delete() else write(value)
        }

    private fun read(): String? = try {
        val bytes = file.readFully()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
        cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES).decodeToString()
    } catch (_: IOException) {
        null
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun write(token: String) {
        val encrypted = try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key())
            cipher.iv + cipher.doFinal(token.encodeToByteArray())
        } catch (_: GeneralSecurityException) {
            // Better none than the one of somebody else.
            file.delete()
            return
        }
        try {
            val out = file.startWrite()
            try {
                out.write(encrypted)
                file.finishWrite(out)
            } catch (_: IOException) {
                file.failWrite(out)
                file.delete()
            }
        } catch (_: IOException) {
            file.delete()
        }
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_BITS)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(spec) }.generateKey()
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_BITS = 256
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
