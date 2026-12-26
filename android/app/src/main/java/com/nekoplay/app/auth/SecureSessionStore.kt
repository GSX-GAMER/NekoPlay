package com.nekoplay.app.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stores sensitive user secrets (YouTube Music session JSON, Spotify `sp_dc` cookie,
 * Deezer user ID, optional ListenBrainz token) encrypted with Android Keystore AES-256-GCM.
 *
 * Secrets are never written in plaintext and never logged.
 */
@Singleton
class SecureSessionStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private fun secretFile(name: String): File = File(context.noBackupFilesDir, name)

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    // YouTube Music (Google)
    @Synchronized
    fun saveSessionJson(sessionJson: String): Boolean = saveEncrypted(SESSION_FILENAME, sessionJson)

    @Synchronized
    fun loadSessionJson(): String? = loadEncrypted(SESSION_FILENAME)

    @Synchronized
    fun clear() = deleteEncrypted(SESSION_FILENAME)

    // Spotify (`sp_dc`)
    @Synchronized
    fun saveSpotifyCookie(spDc: String): Boolean = saveEncrypted(SPOTIFY_FILENAME, spDc)

    @Synchronized
    fun loadSpotifyCookie(): String? = loadEncrypted(SPOTIFY_FILENAME)

    @Synchronized
    fun clearSpotifyCookie() = deleteEncrypted(SPOTIFY_FILENAME)

    // Deezer User ID
    @Synchronized
    fun saveDeezerUserId(userId: String): Boolean = saveEncrypted(DEEZER_FILENAME, userId)

    @Synchronized
    fun loadDeezerUserId(): String? = loadEncrypted(DEEZER_FILENAME)

    @Synchronized
    fun clearDeezerUserId() = deleteEncrypted(DEEZER_FILENAME)

    // ListenBrainz Token
    @Synchronized
    fun saveListenBrainzToken(token: String): Boolean = saveEncrypted(LB_TOKEN_FILENAME, token)

    @Synchronized
    fun loadListenBrainzToken(): String? = loadEncrypted(LB_TOKEN_FILENAME)

    @Synchronized
    fun clearListenBrainzToken() = deleteEncrypted(LB_TOKEN_FILENAME)

    private fun saveEncrypted(fileName: String, plaintext: String): Boolean {
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))

            val payload = ByteBuffer.allocate(4 + iv.size + ciphertext.size)
                .putInt(iv.size)
                .put(iv)
                .put(ciphertext)
                .array()

            val target = secretFile(fileName)
            val tmp = secretFile("$fileName.tmp")
            tmp.writeText(Base64.encodeToString(payload, Base64.NO_WRAP), Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            true
        }.getOrElse { false }
    }

    private fun loadEncrypted(fileName: String): String? {
        val target = secretFile(fileName)
        if (!target.exists()) return null
        return runCatching {
            val raw = Base64.decode(target.readText(Charsets.UTF_8).trim(), Base64.NO_WRAP)
            val buffer = ByteBuffer.wrap(raw)
            val ivLen = buffer.int
            if (ivLen <= 0 || ivLen > 32) return null
            val iv = ByteArray(ivLen)
            buffer.get(iv)
            val ciphertext = ByteArray(buffer.remaining())
            buffer.get(ciphertext)

            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun deleteEncrypted(fileName: String) {
        runCatching {
            secretFile(fileName).delete()
            secretFile("$fileName.tmp").delete()
        }
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "nekoplay_ytm_session_aes256"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val SESSION_FILENAME = "ytm_session.enc"
        private const val SPOTIFY_FILENAME = "spotify_spdc.enc"
        private const val DEEZER_FILENAME = "deezer_uid.enc"
        private const val LB_TOKEN_FILENAME = "lb_token.enc"
    }
}
