package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.AlertThresholds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom

private val Context.cadenceDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "cadence_settings"
)

enum class AppThemeMode(val label: String) {
    SYSTEM("System"),
    DAYLIGHT("Daylight"),
    OBSIDIAN("Obsidian");

    companion object {
        fun fromStored(value: String?): AppThemeMode {
            return entries.firstOrNull { it.name == value } ?: SYSTEM
        }
    }
}

data class UserSettings(
    val isPinConfigured: Boolean = false,
    val globalAlerts: AlertThresholds = AlertThresholds(),
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM
)

object PinCrypto {
    fun generateSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    fun hashPin(pin: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = "$salt:$pin".toByteArray(Charsets.UTF_8)
        val hashBytes = digest.digest(input)
        return hashBytes.joinToString("") { "%02x".format(it) }
    }
}

class UserSettingsStore(private val context: Context) {

    private object Keys {
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val PIN_SALT = stringPreferencesKey("pin_salt")
        val ALERT_1_ENABLED = booleanPreferencesKey("alert_1_enabled")
        val ALERT_1_MINUTES = intPreferencesKey("alert_1_minutes")
        val ALERT_2_ENABLED = booleanPreferencesKey("alert_2_enabled")
        val ALERT_2_MINUTES = intPreferencesKey("alert_2_minutes")
        val ALERT_3_ENABLED = booleanPreferencesKey("alert_3_enabled")
        val ALERT_3_MINUTES = intPreferencesKey("alert_3_minutes")
        val THEME_MODE = stringPreferencesKey("theme_mode")
    }

    val settingsFlow: Flow<UserSettings> = context.cadenceDataStore.data.map { prefs ->
        val pinHash = prefs[Keys.PIN_HASH]
        UserSettings(
            isPinConfigured = !pinHash.isNullOrEmpty(),
            globalAlerts = AlertThresholds(
                alert1Enabled = prefs[Keys.ALERT_1_ENABLED] ?: true,
                alert1Minutes = prefs[Keys.ALERT_1_MINUTES] ?: 5,
                alert2Enabled = prefs[Keys.ALERT_2_ENABLED] ?: true,
                alert2Minutes = prefs[Keys.ALERT_2_MINUTES] ?: 2,
                alert3Enabled = prefs[Keys.ALERT_3_ENABLED] ?: true,
                alert3Minutes = prefs[Keys.ALERT_3_MINUTES] ?: 1
            ),
            themeMode = AppThemeMode.fromStored(prefs[Keys.THEME_MODE])
        )
    }

    suspend fun getCurrentSettings(): UserSettings = settingsFlow.first()

    suspend fun setPin(pin: String) {
        val salt = PinCrypto.generateSalt()
        val hash = PinCrypto.hashPin(pin, salt)
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.PIN_SALT] = salt
            prefs[Keys.PIN_HASH] = hash
        }
    }

    suspend fun verifyPin(pin: String): Boolean {
        val prefs = context.cadenceDataStore.data.first()
        val salt = prefs[Keys.PIN_SALT] ?: return false
        val expectedHash = prefs[Keys.PIN_HASH] ?: return false
        val actualHash = PinCrypto.hashPin(pin, salt)
        return MessageDigest.isEqual(
            expectedHash.toByteArray(Charsets.UTF_8),
            actualHash.toByteArray(Charsets.UTF_8)
        )
    }

    suspend fun updateGlobalAlerts(alerts: AlertThresholds) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.ALERT_1_ENABLED] = alerts.alert1Enabled
            prefs[Keys.ALERT_1_MINUTES] = alerts.alert1Minutes.coerceIn(1, 180)
            prefs[Keys.ALERT_2_ENABLED] = alerts.alert2Enabled
            prefs[Keys.ALERT_2_MINUTES] = alerts.alert2Minutes.coerceIn(1, 180)
            prefs[Keys.ALERT_3_ENABLED] = alerts.alert3Enabled
            prefs[Keys.ALERT_3_MINUTES] = alerts.alert3Minutes.coerceIn(1, 180)
        }
    }

    suspend fun updateThemeMode(mode: AppThemeMode) {
        context.cadenceDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }
}
