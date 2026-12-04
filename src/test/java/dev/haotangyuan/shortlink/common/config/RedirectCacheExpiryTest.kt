package dev.haotangyuan.shortlink.common.config

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Duration

class RedirectCacheExpiryTest {

    private val expiry = RedirectCacheExpiry(Duration.ofMinutes(5))

    private fun entryExpiringIn(millis: Long) =
        RedirectCacheEntry("https://example.com", System.currentTimeMillis() + millis)

    @Test
    fun linkExpiringSoonerThanIdleTimeUsesItsOwnDeadline() {
        val nanos = expiry.expireAfterCreate("k", entryExpiringIn(10_000L), 0L)

        // 允许测试执行耗时带来的误差
        assertTrue(nanos in Duration.ofSeconds(9).toNanos()..Duration.ofSeconds(10).toNanos())
    }

    @Test
    fun longLivedLinkIsCappedByIdleTime() {
        val nanos = expiry.expireAfterCreate("k", entryExpiringIn(Duration.ofDays(1).toMillis()), 0L)

        assertEquals(Duration.ofMinutes(5).toNanos(), nanos)
    }

    @Test
    fun readingAnEntryNeverExtendsItPastItsDeadline() {
        // 修复前用的是 expireAfterAccess：每次访问都把过期时间推后 5 分钟，过了有效期的热点链接仍能跳转
        val nanos = expiry.expireAfterRead("k", entryExpiringIn(10_000L), 0L, Duration.ofMinutes(5).toNanos())

        assertTrue(nanos <= Duration.ofSeconds(10).toNanos())
    }

    @Test
    fun alreadyExpiredEntryExpiresImmediately() {
        assertEquals(0L, expiry.expireAfterCreate("k", entryExpiringIn(-1_000L), 0L))
    }
}
