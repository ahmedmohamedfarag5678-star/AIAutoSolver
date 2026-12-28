package com.aiautosolver.data.repository

import com.aiautosolver.data.network.GeminiApiClient
import com.aiautosolver.data.network.GeminiApiException
import com.aiautosolver.data.network.RateLimiter
import com.aiautosolver.data.security.SecureSettingsStore
import com.aiautosolver.domain.model.AppSettings
import com.aiautosolver.domain.model.DailyUsage
import com.aiautosolver.domain.model.ReferenceDocument
import com.aiautosolver.domain.model.SolveResponse

/**
 * Single source of truth coordinating encrypted settings, rate limiting,
 * daily usage tracking, and Gemini API image solving.
 */
class SolverRepository(
    private val settingsStore: SecureSettingsStore,
    private val apiClient: GeminiApiClient = GeminiApiClient(),
    private val rateLimiter: RateLimiter = RateLimiter()
) {

    fun loadSettings(): AppSettings = settingsStore.loadSettings()

    fun saveSettings(settings: AppSettings) {
        settingsStore.saveSettings(settings)
    }

    fun loadDailyUsage(dailyLimit: Int): DailyUsage = settingsStore.loadDailyUsage(dailyLimit)

    fun remainingCooldownMs(settings: AppSettings): Long {
        return rateLimiter.remainingCooldownMs(
            nowMs = System.currentTimeMillis(),
            cooldownMs = settings.cooldownSeconds * 1000L
        )
    }

    fun canAcceptRequest(settings: AppSettings): Boolean {
        val usage = settingsStore.loadDailyUsage(settings.dailyLimit)
        val decision = rateLimiter.check(
            nowMs = System.currentTimeMillis(),
            cooldownMs = settings.cooldownSeconds * 1000L,
            requestsToday = usage.requestsToday,
            dailyLimit = settings.dailyLimit
        )
        return decision is RateLimiter.Decision.Allowed
    }

    suspend fun solveQuestionSheet(
        jpegBytes: ByteArray,
        settings: AppSettings,
        activeReferences: List<ReferenceDocument> = emptyList()
    ): Result<SolveResult> {
        val now = System.currentTimeMillis()
        val usage = settingsStore.loadDailyUsage(settings.dailyLimit)

        when (
            val decision = rateLimiter.check(
                nowMs = now,
                cooldownMs = settings.cooldownSeconds * 1000L,
                requestsToday = usage.requestsToday,
                dailyLimit = settings.dailyLimit
            )
        ) {
            is RateLimiter.Decision.Cooldown -> {
                val sec = (decision.remainingMs / 1000L).coerceAtLeast(1L)
                return Result.failure(
                    GeminiApiException(
                        message = "Cooling down (${sec}s) to stay within API limits.",
                        isRetryable = true
                    )
                )
            }
            is RateLimiter.Decision.DailyLimitReached -> {
                return Result.failure(
                    GeminiApiException(
                        message = "Daily request limit reached (${decision.limit}/${decision.limit}). You can adjust it in Settings.",
                        isRetryable = false
                    )
                )
            }
            RateLimiter.Decision.Allowed -> Unit
        }

        rateLimiter.markRequestStarted(now)
        val start = System.currentTimeMillis()

        return try {
            val response = try {
                apiClient.solveImage(jpegBytes, settings, activeReferences)
            } catch (primaryError: Exception) {
                val shouldFallback = !settings.isUsingProxy &&
                    settings.backupApiKey.isNotBlank() &&
                    (primaryError is GeminiApiException && (primaryError.isRetryable || primaryError.statusCode == 404 || primaryError.statusCode == 429))
                if (shouldFallback) {
                    val backupSettings = settings.copy(
                        apiKey = settings.backupApiKey,
                        modelName = settings.backupModelName.ifBlank { "gemini-3.5-flash-lite" }
                    )
                    apiClient.solveImage(jpegBytes, backupSettings, activeReferences)
                } else {
                    throw primaryError
                }
            }
            val latencyMs = System.currentTimeMillis() - start
            val updatedUsage = settingsStore.incrementDailyUsage(settings.dailyLimit)
            Result.success(
                SolveResult(
                    response = response,
                    latencyMs = latencyMs,
                    updatedUsage = updatedUsage
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    data class SolveResult(
        val response: SolveResponse,
        val latencyMs: Long,
        val updatedUsage: DailyUsage
    )
}
