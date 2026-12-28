package com.aiautosolver.data.security

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.aiautosolver.BuildConfig
import com.aiautosolver.domain.model.AppSettings
import com.aiautosolver.domain.model.DailyUsage
import com.aiautosolver.domain.model.PreferredLanguage
import java.time.LocalDate

/**
 * Stores user-entered API credentials and preferences encrypted at rest
 * using Android Keystore (AES-256-GCM). Never commits or hardcodes secrets.
 */
class SecureSettingsStore(context: Context) {

    private val prefs: SharedPreferences = createEncryptedPrefs(context)

    private fun createEncryptedPrefs(context: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            Log.w(TAG, "EncryptedSharedPreferences unavailable; falling back to private prefs", e)
            context.getSharedPreferences(FALLBACK_PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    fun loadSettings(): AppSettings {
        val langCode = prefs.getString(KEY_LANGUAGE, PreferredLanguage.AUTO.code)
        val language = PreferredLanguage.entries.firstOrNull { it.code == langCode }
            ?: PreferredLanguage.AUTO

        val savedProxy = prefs.getString(KEY_PROXY_URL, null)
        val effectiveProxy = if (!savedProxy.isNullOrBlank()) {
            savedProxy
        } else {
            BuildConfig.DEFAULT_PROXY_URL
        }

        val savedModel = prefs.getString(KEY_MODEL, null)
        val effectiveModel = if (!savedModel.isNullOrBlank()) {
            savedModel
        } else {
            BuildConfig.DEFAULT_GEMINI_MODEL
        }

        return AppSettings(
            apiKey = prefs.getString(KEY_API_KEY, "") ?: "",
            backupApiKey = prefs.getString(KEY_BACKUP_API_KEY, "") ?: "",
            backupModelName = prefs.getString(KEY_BACKUP_MODEL, "gemini-3.5-flash-lite") ?: "gemini-3.5-flash-lite",
            proxyUrl = effectiveProxy,
            modelName = effectiveModel,
            cooldownSeconds = prefs.getInt(KEY_COOLDOWN_SEC, 4).coerceIn(2, 30),
            dailyLimit = prefs.getInt(KEY_DAILY_LIMIT, 50).coerceIn(5, 500),
            includeExplanations = prefs.getBoolean(KEY_INCLUDE_EXPLANATIONS, true),
            preferredLanguage = language
        )
    }

    fun saveSettings(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_API_KEY, settings.apiKey.trim())
            .putString(KEY_BACKUP_API_KEY, settings.backupApiKey.trim())
            .putString(KEY_BACKUP_MODEL, settings.backupModelName.trim().ifBlank { "gemini-3.5-flash-lite" })
            .putString(KEY_PROXY_URL, settings.proxyUrl.trim())
            .putString(KEY_MODEL, settings.modelName.trim().ifBlank { BuildConfig.DEFAULT_GEMINI_MODEL })
            .putInt(KEY_COOLDOWN_SEC, settings.cooldownSeconds.coerceIn(2, 30))
            .putInt(KEY_DAILY_LIMIT, settings.dailyLimit.coerceIn(5, 500))
            .putBoolean(KEY_INCLUDE_EXPLANATIONS, settings.includeExplanations)
            .putString(KEY_LANGUAGE, settings.preferredLanguage.code)
            .apply()
    }

    fun loadDailyUsage(dailyLimit: Int): DailyUsage {
        val today = LocalDate.now().toString()
        val storedDate = prefs.getString(KEY_USAGE_DATE, "")
        val count = if (storedDate == today) {
            prefs.getInt(KEY_USAGE_COUNT, 0)
        } else {
            0
        }
        return DailyUsage(dateKey = today, requestsToday = count, dailyLimit = dailyLimit)
    }

    fun incrementDailyUsage(dailyLimit: Int): DailyUsage {
        val today = LocalDate.now().toString()
        val current = loadDailyUsage(dailyLimit)
        val nextCount = current.requestsToday + 1
        prefs.edit()
            .putString(KEY_USAGE_DATE, today)
            .putInt(KEY_USAGE_COUNT, nextCount)
            .apply()
        return DailyUsage(dateKey = today, requestsToday = nextCount, dailyLimit = dailyLimit)
    }

    companion object {
        private const val TAG = "SecureSettingsStore"
        private const val PREFS_NAME = "ai_auto_solver_secure_prefs"
        private const val FALLBACK_PREFS_NAME = "ai_auto_solver_prefs"

        private const val KEY_API_KEY = "gemini_api_key"
        private const val KEY_BACKUP_API_KEY = "gemini_backup_api_key"
        private const val KEY_BACKUP_MODEL = "gemini_backup_model"
        private const val KEY_PROXY_URL = "proxy_url"
        private const val KEY_MODEL = "gemini_model"
        private const val KEY_COOLDOWN_SEC = "cooldown_seconds"
        private const val KEY_DAILY_LIMIT = "daily_limit"
        private const val KEY_INCLUDE_EXPLANATIONS = "include_explanations"
        private const val KEY_LANGUAGE = "preferred_language"
        private const val KEY_USAGE_DATE = "usage_date"
        private const val KEY_USAGE_COUNT = "usage_count"
    }
}
