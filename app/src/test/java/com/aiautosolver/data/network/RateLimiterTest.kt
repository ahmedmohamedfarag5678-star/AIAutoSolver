package com.aiautosolver.data.network

import org.junit.Assert.assertTrue
import org.junit.Test

class RateLimiterTest {

    @Test
    fun enforcesCooldownAndDailyLimit() {
        val limiter = RateLimiter()

        assertTrue(
            limiter.check(nowMs = 10_000L, cooldownMs = 4_000L, requestsToday = 0, dailyLimit = 50)
                is RateLimiter.Decision.Allowed
        )

        limiter.markRequestStarted(10_000L)

        val cooldown = limiter.check(nowMs = 12_500L, cooldownMs = 4_000L, requestsToday = 1, dailyLimit = 50)
        assertTrue(cooldown is RateLimiter.Decision.Cooldown)

        assertTrue(
            limiter.check(nowMs = 14_500L, cooldownMs = 4_000L, requestsToday = 1, dailyLimit = 50)
                is RateLimiter.Decision.Allowed
        )

        val dailyCap = limiter.check(nowMs = 20_000L, cooldownMs = 4_000L, requestsToday = 50, dailyLimit = 50)
        assertTrue(dailyCap is RateLimiter.Decision.DailyLimitReached)
    }
}
