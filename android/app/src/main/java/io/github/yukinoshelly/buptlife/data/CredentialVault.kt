package io.github.yukinoshelly.buptlife.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import io.github.yukinoshelly.buptlife.core.campus.jwgl.JwglLoginSession
import io.github.yukinoshelly.buptlife.core.campus.ucloud.UcloudRole
import io.github.yukinoshelly.buptlife.core.campus.ucloud.UcloudSessionStore
import io.github.yukinoshelly.buptlife.core.campus.ucloud.UcloudTokenSession
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Serializable
data class StoredJwglCredentials(
    val userNo: String,
    val name: String,
    val token: String,
    val password: String? = null,
)

@Serializable
private data class StoredUcloudRole(
    val id: String,
    val roleName: String,
)

@Serializable
private data class StoredUcloudSession(
    val userId: String,
    val userName: String,
    val realName: String,
    val accessToken: String,
    val refreshToken: String,
    val roleId: String,
    val roles: List<StoredUcloudRole> = emptyList(),
)

/**
 * Hardware-backed Android Keystore AES-256-GCM vault for campus tokens and optional credentials.
 * Zero plaintext secrets are written to disk.
 */
class CredentialVault(context: Context) : UcloudSessionStore {
    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "bupt_life_vault_aes256_v2"
        private const val PREFS_NAME = "bupt_life_vault_v2"
        private const val KEY_JWGL = "jwgl_enc"
        private const val KEY_UCLOUD = "ucloud_enc"
        private const val KEY_OCR = "ocr_enc"
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128

        private val json = Json { ignoreUnknownKeys = true }
    }

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
        val combined = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String? = runCatching {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        if (combined.size <= GCM_IV_BYTES) return null
        val iv = combined.copyOfRange(0, GCM_IV_BYTES)
        val ciphertext = combined.copyOfRange(GCM_IV_BYTES, combined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
    }.getOrNull()

    fun readJwgl(): StoredJwglCredentials? = synchronized(lock) {
        val enc = prefs.getString(KEY_JWGL, null) ?: return null
        val plain = decrypt(enc) ?: return null
        runCatching { json.decodeFromString<StoredJwglCredentials>(plain) }.getOrNull()
    }

    fun writeJwgl(session: JwglLoginSession, rememberedPassword: String?) = synchronized(lock) {
        val existingPwd = readJwgl()?.password
        val payload = StoredJwglCredentials(
            userNo = session.userNo,
            name = session.name,
            token = session.token,
            password = rememberedPassword ?: existingPwd,
        )
        prefs.edit().putString(KEY_JWGL, encrypt(json.encodeToString(payload))).apply()
    }

    fun saveJwgl(creds: StoredJwglCredentials) = synchronized(lock) {
        prefs.edit().putString(KEY_JWGL, encrypt(json.encodeToString(creds))).apply()
    }

    fun clearJwgl() = synchronized(lock) {
        prefs.edit().remove(KEY_JWGL).apply()
    }

    override fun read(): UcloudTokenSession? = synchronized(lock) {
        val enc = prefs.getString(KEY_UCLOUD, null) ?: return null
        val plain = decrypt(enc) ?: return null
        val dto = runCatching { json.decodeFromString<StoredUcloudSession>(plain) }.getOrNull() ?: return null
        UcloudTokenSession(
            userId = dto.userId,
            userName = dto.userName,
            realName = dto.realName,
            accessToken = dto.accessToken,
            refreshToken = dto.refreshToken,
            roleId = dto.roleId,
            roles = dto.roles.map { UcloudRole(it.id, it.roleName) },
        )
    }

    override fun write(session: UcloudTokenSession) = synchronized(lock) {
        val dto = StoredUcloudSession(
            userId = session.userId,
            userName = session.userName,
            realName = session.realName,
            accessToken = session.accessToken,
            refreshToken = session.refreshToken,
            roleId = session.roleId,
            roles = session.roles.map { StoredUcloudRole(it.id, it.roleName) },
        )
        prefs.edit().putString(KEY_UCLOUD, encrypt(json.encodeToString(dto))).apply()
    }

    override fun clear() = synchronized(lock) {
        prefs.edit().remove(KEY_UCLOUD).apply()
    }

    fun readOcrToken(): String? = synchronized(lock) {
        val enc = prefs.getString(KEY_OCR, null) ?: return null
        decrypt(enc)
    }

    fun writeOcrToken(token: String) = synchronized(lock) {
        if (token.isBlank()) {
            prefs.edit().remove(KEY_OCR).apply()
        } else {
            prefs.edit().putString(KEY_OCR, encrypt(token.trim())).apply()
        }
    }

    fun hasOcrToken(): Boolean = !readOcrToken().isNullOrBlank()
}
