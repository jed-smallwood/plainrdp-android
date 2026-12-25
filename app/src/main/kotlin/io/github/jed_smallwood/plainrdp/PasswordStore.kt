package io.github.jed_smallwood.plainrdp

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The saved passwords, by connection id, or [desktopLoginId]. The file holds them encrypted with
 * a key that never leaves Android Keystore, so a copy of it is of no use
 * elsewhere. Not for the main thread: Keystore can be slow.
 */
class PasswordStore(private val file: File) {
    /** Null if there is none, or it can't be decrypted any more. */
    @Synchronized
    fun get(id: String): String? {
        val sealed = read().optString(id).ifEmpty { return null }
        return try {
            open(key(), id, sealed)
        } catch (_: GeneralSecurityException) {
            null
        }
    }

    @Synchronized
    fun ids(): Set<String> = read().keys().asSequence().toSet()

    @Synchronized
    @Throws(IOException::class, GeneralSecurityException::class)
    fun set(id: String, password: String) = write(read().put(id, seal(key(), id, password)))

    @Synchronized
    @Throws(IOException::class)
    fun remove(id: String) {
        val passwords = read()
        if (passwords.remove(id) != null) write(passwords)
    }

    private fun read(): JSONObject = try {
        JSONObject(AtomicFile(file).readFully().decodeToString())
    } catch (_: IOException) {
        JSONObject()
    } catch (_: JSONException) {
        JSONObject()
    }

    private fun write(passwords: JSONObject) {
        val atomic = AtomicFile(file)
        val out = atomic.startWrite()
        try {
            out.write(passwords.toString().encodeToByteArray())
            atomic.finishWrite(out)
        } catch (e: IOException) {
            atomic.failWrite(out)
            throw e
        }
    }

    private fun key(): SecretKey {
        val keystore = KeyStore.getInstance(KEYSTORE).apply {
            try {
                load(null)
            } catch (e: IOException) {
                throw GeneralSecurityException(e)
            }
        }
        (keystore.getKey(KEY_NAME, null) as SecretKey?)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(
            KEY_NAME, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
            .apply { init(spec) }
            .generateKey()
    }

    companion object {
        /** The id for the password of a connection's [DesktopLogin]. */
        fun desktopLoginId(id: String) = "$id/desktop"

        private const val KEYSTORE = "AndroidKeyStore"
        private const val KEY_NAME = "passwords"
        private const val CIPHER = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128

        /** The id is sealed in too, so one connection's password can't be passed off as another's. */
        @Throws(GeneralSecurityException::class)
        fun seal(key: SecretKey, id: String, password: String): String {
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            cipher.updateAAD(id.encodeToByteArray())
            val sealed = cipher.doFinal(password.encodeToByteArray())
            check(cipher.iv.size == IV_BYTES)
            return Base64.getEncoder().encodeToString(cipher.iv + sealed)
        }

        @Throws(GeneralSecurityException::class)
        fun open(key: SecretKey, id: String, sealed: String): String {
            val bytes = try {
                Base64.getDecoder().decode(sealed)
            } catch (e: IllegalArgumentException) {
                throw GeneralSecurityException(e)
            }
            if (bytes.size < IV_BYTES) throw GeneralSecurityException("Too short")
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
            cipher.updateAAD(id.encodeToByteArray())
            return cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES).decodeToString()
        }
    }
}
