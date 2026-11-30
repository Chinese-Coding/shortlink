package dev.haotangyuan.shortlink.service.impl

import dev.haotangyuan.shortlink.dao.entity.LinkAccessStatsDO
import dev.haotangyuan.shortlink.dao.mapper.LinkAccessStatsMapper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyList
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.data.redis.core.StringRedisTemplate
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.Date

class LinkTodayStatsQueryTest {

    /** Mockito 的 any() 返回 null，Kotlin 非空参数需要经泛型绕过空检查。 */
    @Suppress("UNCHECKED_CAST")
    private fun <T> anyNonNull(): T {
        ArgumentMatchers.any<T>()
        return null as T
    }

    @Test
    fun returnsEmptyResultWithoutCallingDependencies() {
        val redisTemplate = mock(StringRedisTemplate::class.java)
        val mapper = mock(LinkAccessStatsMapper::class.java)
        val query = LinkTodayStatsQuery(redisTemplate, mapper, FIXED_CLOCK)

        assertEquals(emptyMap<String, LinkTodayStatsQuery.TodayStats>(), query.findByShortUrls(emptyList()))

        verify(redisTemplate, never()).execute<List<*>>(any(), anyList<String>(), any<Any>())
        verify(mapper, never()).listTodayPvByShortUrls(anyList(), anyNonNull<Date>())
    }

    @Test
    fun combinesDatabasePvAndRedisUvUipByListPosition() {
        val redisTemplate = mock(StringRedisTemplate::class.java)
        val mapper = mock(LinkAccessStatsMapper::class.java)
        `when`(mapper.listTodayPvByShortUrls(anyList(), anyNonNull<Date>())).thenReturn(
            listOf(LinkAccessStatsDO(
                fullShortUrl = "s/one",
                pv = 7,
            ))
        )
        `when`(redisTemplate.execute<List<*>>(any(), anyList<String>(), eq("s/one,s/two")))
            .thenReturn(listOf(11L, 12L), listOf(21L, 22L))
        val query = LinkTodayStatsQuery(redisTemplate, mapper, FIXED_CLOCK)

        val result = query.findByShortUrls(listOf("s/one", "s/two"))

        assertEquals(LinkTodayStatsQuery.TodayStats(7, 11, 21), result["s/one"])
        assertEquals(LinkTodayStatsQuery.TodayStats(0, 12, 22), result["s/two"])
    }

    @Test
    fun fallsBackToZeroWhenDataStoresAreUnavailable() {
        val redisTemplate = mock(StringRedisTemplate::class.java)
        val mapper = mock(LinkAccessStatsMapper::class.java)
        `when`(mapper.listTodayPvByShortUrls(anyList(), anyNonNull<Date>()))
            .thenThrow(IllegalStateException("db unavailable"))
        `when`(redisTemplate.execute<List<*>>(any(), anyList<String>(), any<Any>()))
            .thenThrow(IllegalStateException("redis unavailable"))
        val query = LinkTodayStatsQuery(redisTemplate, mapper, FIXED_CLOCK)

        val result = query.findByShortUrls(listOf("s/one"))

        assertEquals(LinkTodayStatsQuery.TodayStats(0, 0, 0), result["s/one"])
    }

    private companion object {
        val FIXED_CLOCK: Clock = Clock.fixed(
            Instant.parse("2026-07-11T04:00:00Z"), ZoneId.of("Asia/Shanghai")
        )
    }
}
