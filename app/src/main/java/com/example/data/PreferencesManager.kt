package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.jarvisDataStore by preferencesDataStore(name = "jarvis_preferences")

data class JarvisPreferences(
    val outputMode: String = "HUD_DUAL", // VOICE, HUD_DUAL, TEXT_ONLY
    val voiceLocale: String = "AUTO", // AUTO, bn-BD, en-US
    val preferredAddress: String = "boss",
    val autoSpeak: Boolean = true,
    val speechRate: Float = 1.0f,
    val firewallStrict: Boolean = true,
    val timezoneOverride: String = "Asia/Dhaka",
    val geminiApiKey: String = "",
    val geminiModel: String = "gemini-3.8-flash"
)

class PreferencesManager(private val context: Context) {

    private object Keys {
        val OUTPUT_MODE = stringPreferencesKey("output_mode")
        val VOICE_LOCALE = stringPreferencesKey("voice_locale")
        val PREFERRED_ADDRESS = stringPreferencesKey("preferred_address")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val FIREWALL_STRICT = booleanPreferencesKey("firewall_strict")
        val TIMEZONE = stringPreferencesKey("timezone_override")
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
    }

    val preferencesFlow: Flow<JarvisPreferences> = context.jarvisDataStore.data.map { prefs ->
        JarvisPreferences(
            outputMode = prefs[Keys.OUTPUT_MODE] ?: "HUD_DUAL",
            voiceLocale = prefs[Keys.VOICE_LOCALE] ?: "AUTO",
            preferredAddress = prefs[Keys.PREFERRED_ADDRESS] ?: "boss",
            autoSpeak = prefs[Keys.AUTO_SPEAK] ?: true,
            speechRate = prefs[Keys.SPEECH_RATE] ?: 1.0f,
            firewallStrict = prefs[Keys.FIREWALL_STRICT] ?: true,
            timezoneOverride = prefs[Keys.TIMEZONE] ?: "Asia/Dhaka",
            geminiApiKey = prefs[Keys.GEMINI_API_KEY] ?: "",
            geminiModel = prefs[Keys.GEMINI_MODEL] ?: "gemini-3.8-flash"
        )
    }

    suspend fun setOutputMode(mode: String) {
        context.jarvisDataStore.edit { it[Keys.OUTPUT_MODE] = mode }
    }

    suspend fun setVoiceLocale(locale: String) {
        context.jarvisDataStore.edit { it[Keys.VOICE_LOCALE] = locale }
    }

    suspend fun setPreferredAddress(address: String) {
        context.jarvisDataStore.edit { it[Keys.PREFERRED_ADDRESS] = address.trim().ifBlank { "boss" } }
    }

    suspend fun setAutoSpeak(enabled: Boolean) {
        context.jarvisDataStore.edit { it[Keys.AUTO_SPEAK] = enabled }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.jarvisDataStore.edit { it[Keys.SPEECH_RATE] = rate.coerceIn(0.6f, 1.6f) }
    }

    suspend fun setFirewallStrict(strict: Boolean) {
        context.jarvisDataStore.edit { it[Keys.FIREWALL_STRICT] = strict }
    }

    suspend fun setGeminiApiKey(apiKey: String) {
        context.jarvisDataStore.edit { it[Keys.GEMINI_API_KEY] = apiKey.trim() }
    }

    suspend fun setGeminiModel(model: String) {
        context.jarvisDataStore.edit { it[Keys.GEMINI_MODEL] = model.trim().ifBlank { "gemini-3.8-flash" } }
    }
}
