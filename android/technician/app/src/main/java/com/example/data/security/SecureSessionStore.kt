package com.example.data.security

import android.content.Context
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class TechnicianSession(
    val userId: String,
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMs: Long,
    val employeeId: String,
    val fullName: String,
    val email: String,
    val phone: String,
    val city: String,
    val region: String,
    val oem: String,
    val vendor: String,
    val reportingManager: String,
    val specialization: String,
    val avatarUrl: String = "",
    val isOfflineSandbox: Boolean = false,
)

/**
 * Encrypts sensitive session tokens using Android Keystore AES-256-GCM before persisting
 * in private SharedPreferences (never stores plaintext tokens or service-role keys).
 */
class SecureSessionStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val appContext = context.applicationContext

    fun getOrCreateDeviceId(): String {
        val existing = prefs.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val androidId = runCatching {
            Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty()
        val id = if (androidId.isNotBlank()) "AND-$androidId" else "DEV-${UUID.randomUUID().toString().take(12)}"
        prefs.edit().putString(KEY_DEVICE_ID, id).apply()
        return id
    }

    @Volatile private var active: TechnicianSession? = null
    fun saveSession(session: TechnicianSession, remember: Boolean) {
        active = session
        if (!remember) { prefs.edit().remove(KEY_USER_ID).putBoolean(KEY_REMEMBER, false).apply(); return }
        prefs.edit()
            .putBoolean(KEY_REMEMBER, remember)
            .putBoolean(KEY_OFFLINE_SANDBOX, session.isOfflineSandbox)
            .putString(KEY_USER_ID, encrypt(session.userId))
            .putString(KEY_ACCESS_TOKEN, encrypt(session.accessToken))
            .putString(KEY_REFRESH_TOKEN, encrypt(session.refreshToken))
            .putLong(KEY_EXPIRES_AT, session.expiresAtMs)
            .putString(KEY_EMP_ID, session.employeeId)
            .putString(KEY_NAME, session.fullName)
            .putString(KEY_EMAIL, session.email)
            .putString(KEY_PHONE, session.phone)
            .putString(KEY_CITY, session.city)
            .putString(KEY_REGION, session.region)
            .putString(KEY_OEM, session.oem)
            .putString(KEY_VENDOR, session.vendor)
            .putString(KEY_MANAGER, session.reportingManager)
            .putString(KEY_SPEC, session.specialization)
            .putString(KEY_AVATAR, session.avatarUrl)
            .apply()
    }

    fun loadSession(): TechnicianSession? {
        active?.let { return it }
        if (!prefs.getBoolean(KEY_REMEMBER, false)) return null
        val userId = decrypt(prefs.getString(KEY_USER_ID, null)) ?: return null
        if (userId.isBlank()) return null
        return TechnicianSession(
            userId = userId,
            accessToken = decrypt(prefs.getString(KEY_ACCESS_TOKEN, null)).orEmpty(),
            refreshToken = decrypt(prefs.getString(KEY_REFRESH_TOKEN, null)).orEmpty(),
            expiresAtMs = prefs.getLong(KEY_EXPIRES_AT, 0L),
            employeeId = prefs.getString(KEY_EMP_ID, "").orEmpty(),
            fullName = prefs.getString(KEY_NAME, "").orEmpty(),
            email = prefs.getString(KEY_EMAIL, "").orEmpty(),
            phone = prefs.getString(KEY_PHONE, "").orEmpty(),
            city = prefs.getString(KEY_CITY, "").orEmpty(),
            region = prefs.getString(KEY_REGION, "").orEmpty(),
            oem = prefs.getString(KEY_OEM, "").orEmpty(),
            vendor = prefs.getString(KEY_VENDOR, "").orEmpty(),
            reportingManager = prefs.getString(KEY_MANAGER, "").orEmpty(),
            specialization = prefs.getString(KEY_SPEC, "").orEmpty(),
            avatarUrl = prefs.getString(KEY_AVATAR, "").orEmpty(),
            isOfflineSandbox = prefs.getBoolean(KEY_OFFLINE_SANDBOX, false),
        )
    }

    fun clearSession() {
        active = null
        val deviceId = getOrCreateDeviceId()
        val lang = getLanguageCode()
        val shiftActive = isShiftActive()
        prefs.edit().clear()
            .putString(KEY_DEVICE_ID, deviceId)
            .putString(KEY_LANGUAGE, lang)
            .putBoolean(KEY_SHIFT_ACTIVE, shiftActive)
            .apply()
    }

    fun setShiftActive(active: Boolean, startedAtMs: Long? = null) {
        val editor = prefs.edit().putBoolean(KEY_SHIFT_ACTIVE, active)
        if (active && startedAtMs != null) editor.putLong(KEY_SHIFT_STARTED_AT, startedAtMs)
        if (!active) editor.remove(KEY_SHIFT_STARTED_AT).remove("private_shift")
        editor.apply()
    }

    fun stockKey(employee:String):String {
        val saved = decrypt(prefs.getString("stock_device_"+employee, null))
        if (!saved.isNullOrBlank()) return saved
        val token = java.util.UUID.randomUUID().toString()
        check(prefs.edit().putString("stock_device_"+employee, encrypt(token)).commit())
        return token
    }

    fun historyEnabled(employee:String) = prefs.getBoolean("auto_shift_v2_"+employee,false)
    fun rememberHistory(employee:String, enabled:Boolean) {
        prefs.edit().putBoolean("auto_shift_v2_"+employee,enabled).apply()
    }

    fun saveSharing(value: String?) {
        if (value == null) prefs.edit().remove("private_shift").apply()
        else prefs.edit().putString("private_shift", encrypt(value)).apply()
    }

    fun loadSharing(): String? = decrypt(prefs.getString("private_shift", null))

    fun isShiftActive(): Boolean = prefs.getBoolean(KEY_SHIFT_ACTIVE, false)

    fun getShiftStartedAtMs(): Long? =
        if (prefs.contains(KEY_SHIFT_STARTED_AT)) prefs.getLong(KEY_SHIFT_STARTED_AT, 0L) else null

    fun setLastSyncMs(ms: Long) = prefs.edit().putLong(KEY_LAST_SYNC_MS, ms).apply()
    fun getLastSyncMs(): Long = prefs.getLong(KEY_LAST_SYNC_MS, 0L)

    fun setLanguageCode(code: String) = prefs.edit().putString(KEY_LANGUAGE, code).apply()
    fun getLanguageCode(): String = prefs.getString(KEY_LANGUAGE, "en") ?: "en"

    fun setLocationDisclosureAccepted(accepted: Boolean) =
        prefs.edit().putBoolean(KEY_DISCLOSURE_ACCEPTED, accepted).apply()
    fun isLocationDisclosureAccepted(): Boolean =
        prefs.getBoolean(KEY_DISCLOSURE_ACCEPTED, false)

    fun setLastAlertedBatteryThreshold(threshold: Int) =
        prefs.edit().putInt(KEY_LAST_BATTERY_ALERT, threshold).apply()
    fun getLastAlertedBatteryThreshold(): Int =
        prefs.getInt(KEY_LAST_BATTERY_ALERT, 100)

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    private fun encrypt(plainText: String): String {
        if (plainText.isEmpty()) return ""
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
            val combined = ByteArray(1 + iv.size + cipherBytes.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(cipherBytes, 0, combined, 1 + iv.size, cipherBytes.size)
            Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrElse { "" }
    }

    private fun decrypt(encoded: String?): String? {
        if (encoded.isNullOrBlank()) return null
        return runCatching {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            val ivLen = combined[0].toInt()
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val cipherBytes = combined.copyOfRange(1 + ivLen, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
        }.getOrNull()
    }

    companion object {
        private const val PREFS_NAME = "fleetops_secure_prefs"
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "fleetops_session_aes_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_REMEMBER = "remember_session"
        private const val KEY_OFFLINE_SANDBOX = "offline_sandbox"
        private const val KEY_USER_ID = "user_id_enc"
        private const val KEY_ACCESS_TOKEN = "access_token_enc"
        private const val KEY_REFRESH_TOKEN = "refresh_token_enc"
        private const val KEY_EXPIRES_AT = "expires_at_ms"
        private const val KEY_EMP_ID = "employee_id"
        private const val KEY_NAME = "full_name"
        private const val KEY_EMAIL = "email"
        private const val KEY_PHONE = "phone"
        private const val KEY_CITY = "city"
        private const val KEY_REGION = "region"
        private const val KEY_OEM = "oem"
        private const val KEY_VENDOR = "vendor"
        private const val KEY_MANAGER = "reporting_manager"
        private const val KEY_SPEC = "specialization"
        private const val KEY_AVATAR = "avatar_url"
        private const val KEY_SHIFT_ACTIVE = "shift_active"
        private const val KEY_SHIFT_STARTED_AT = "shift_started_at"
        private const val KEY_LAST_SYNC_MS = "last_sync_ms"
        private const val KEY_LANGUAGE = "app_language"
        private const val KEY_DISCLOSURE_ACCEPTED = "disclosure_accepted"
        private const val KEY_LAST_BATTERY_ALERT = "last_battery_alert"
    }
}
