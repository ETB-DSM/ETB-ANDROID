package com.aicane.app.data.local

import android.content.Context
import com.aicane.app.ble.CanePinStore
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TokenStorage @Inject constructor(@ApplicationContext context: Context) : CanePinStore {

    private val prefs = EncryptedSharedPreferences.create(
        context,
        "aicane_secure_prefs",
        MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    init {
        // 서버 기기 등록을 없애면서(지팡이는 BLE 전용) 예전 버전이 저장한 기기 ID를 지운다.
        if (prefs.contains(KEY_DEVICE_ID_LEGACY)) prefs.edit().remove(KEY_DEVICE_ID_LEGACY).apply()
    }

    var accessToken: String?
        get() = prefs.getString(KEY_ACCESS_TOKEN, null)
        set(value) = prefs.edit().putString(KEY_ACCESS_TOKEN, value).apply()

    var refreshToken: String?
        get() = prefs.getString(KEY_REFRESH_TOKEN, null)
        set(value) = prefs.edit().putString(KEY_REFRESH_TOKEN, value).apply()

    var userId: String?
        get() = prefs.getString(KEY_USER_ID, null)
        set(value) = prefs.edit().putString(KEY_USER_ID, value).apply()

    var userName: String?
        get() = prefs.getString(KEY_USER_NAME, null)
        set(value) = prefs.edit().putString(KEY_USER_NAME, value).apply()

    var userEmail: String?
        get() = prefs.getString(KEY_USER_EMAIL, null)
        set(value) = prefs.edit().putString(KEY_USER_EMAIL, value).apply()

    override fun loadCanePin(address: String): String? =
        prefs.getString(KEY_CANE_PIN, null).takeIf { prefs.getString(KEY_CANE_ADDRESS, null) == address }

    override fun saveCanePin(address: String, pin: String) =
        prefs.edit().putString(KEY_CANE_ADDRESS, address).putString(KEY_CANE_PIN, pin).apply()

    override fun clearCanePin() = prefs.edit().remove(KEY_CANE_ADDRESS).remove(KEY_CANE_PIN).apply()

    fun clearAll() = prefs.edit().clear().apply()

    companion object {
        private const val KEY_ACCESS_TOKEN  = "access_token"
        private const val KEY_REFRESH_TOKEN = "refresh_token"
        private const val KEY_USER_ID       = "user_id"
        private const val KEY_USER_NAME     = "user_name"
        private const val KEY_USER_EMAIL    = "user_email"
        private const val KEY_CANE_ADDRESS  = "cane_address"
        private const val KEY_CANE_PIN      = "cane_pin"

        /** 서버 기기 등록 시절 저장하던 키. 남아 있으면 init에서 지운다. */
        private const val KEY_DEVICE_ID_LEGACY = "device_id"
    }
}
