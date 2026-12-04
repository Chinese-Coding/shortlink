package dev.haotangyuan.shortlink.common.config

import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import com.github.benmanes.caffeine.cache.Expiry
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

import java.time.Duration
import java.util.concurrent.locks.ReentrantLock

/**
 * 本地缓存配置
 * 包含短链接跳转相关的本地缓存：
 * 1. redirectLockCache: 本地每键互斥锁，避免跳转热点使用分布式锁导致尾延迟放大
 * 2. redirectCache: 短链接跳转目标 URL 缓存，减少 Redis 网络往返；条目按短链接有效期和空闲时间两者中更早的过期
 */
@Configuration
class LocalCacheConfiguration {

    /**
     * 跳转路径本地互斥锁缓存
     * key: fullShortUrl, value: ReentrantLock
     * 设计目标：避免跳转热点 Key 的分布式锁放大故障域与尾延迟
     */
    @Bean("redirectLockCache")
    fun redirectLockCache(): Cache<String, ReentrantLock> =
        Caffeine.newBuilder()
            .expireAfterAccess(Duration.ofSeconds(60))
            .initialCapacity(1024)
            .maximumSize(8096L)
            .recordStats()
            .build()

    /**
     * 短链接跳转目标 URL 本地缓存
     * key: fullShortUrl, value: originUrl
     * 设计目标：减少 Redis 网络往返，提升热点短链接跳转性能
     * 实际最大存储容量以及过期时间, 避免大量请求涌进服务器
     */
    @Bean("redirectCache")
    fun redirectCache(): Cache<String, RedirectCacheEntry> =
        Caffeine.newBuilder()
            .maximumSize(10_000L)
            .expireAfter(RedirectCacheExpiry(Duration.ofMinutes(5)))
            .recordStats()
            .build()
}

/**
 * 跳转缓存条目
 *
 * @property originUrl 跳转目标 URL
 * @property expireAtMillis 条目的绝对截止时间（毫秒时间戳），不能晚于 Redis 跳转缓存的过期时间
 */
data class RedirectCacheEntry(val originUrl: String, val expireAtMillis: Long)

/**
 * 跳转缓存过期策略：空闲超过 idle 移除，同时不能超过条目自身的截止时间。
 * 只用 expireAfterAccess 时，持续被访问的链接过了有效期仍会留在本地缓存里继续跳转。
 */
class RedirectCacheExpiry(private val idle: Duration) : Expiry<String, RedirectCacheEntry> {

    override fun expireAfterCreate(key: String, value: RedirectCacheEntry, currentTime: Long): Long =
        remainingNanos(value)

    override fun expireAfterUpdate(
        key: String, value: RedirectCacheEntry, currentTime: Long, currentDuration: Long,
    ): Long = remainingNanos(value)

    override fun expireAfterRead(
        key: String, value: RedirectCacheEntry, currentTime: Long, currentDuration: Long,
    ): Long = remainingNanos(value)

    private fun remainingNanos(value: RedirectCacheEntry): Long {
        val untilExpireAt = Duration.ofMillis(value.expireAtMillis - System.currentTimeMillis())
        return minOf(idle, untilExpireAt).toNanos().coerceAtLeast(0L)
    }
}
