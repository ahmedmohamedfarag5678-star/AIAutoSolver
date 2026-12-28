package com.aiautosolver.data.network

/**
 * Pure Kotlin cooldown and daily quota gate to prevent runaway Gemini API usage.
 */
class RateLimiter {

    private var lastRequestMs: Long = 0L

    sealed interface Decision {
        data object Allowed : Decision
        data class Cooldown(val remainingMs: Long) : Decision
        data class DailyLimitReached(val limit: Int) : Decision
    }

    fun check(
        nowMs: Long,
        cooldownMs: Long,
        requestsToday: Int,
        dailyLimit: Int
    ): Decision {
        if (requestsToday >= dailyLimit) {
            return Decision.DailyLimitReached(dailyLimit)
        }
        val elapsed = nowMs - lastRequestMs
        if (lastRequestMs > 0L && elapsed < cooldownMs) {
            return Decision.Cooldown(cooldownMs - elapsed)
        }
        return Decision.Allowed
    }

    fun remainingCooldownMs(nowMs: Long, cooldownMs: Long): Long {
        if (lastRequestMs <= 0L) return 0L
        return (cooldownMs - (nowMs - lastRequestMs)).coerceAtLeast(0L)
    }

    fun markRequestStarted(nowMs: Long) {
        lastRequestMs = nowMs
    }

    fun reset() {
        lastRequestMs = 0L
    }
}
