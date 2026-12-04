package dev.haotangyuan.shortlink.service.impl

import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.STATS_UIP_PREFIX
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.STATS_UV_PREFIX
import dev.haotangyuan.shortlink.dao.mapper.LinkAccessStatsMapper
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.core.io.ClassPathResource
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.DefaultRedisScript
import org.springframework.scripting.support.ResourceScriptSource
import org.springframework.stereotype.Component
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

/**
 * 批量查询短链接的当日 PV、UV 和 UIP。
 */
@Component
class LinkTodayStatsQuery(
    private val stringRedisTemplate: StringRedisTemplate,
    private val linkAccessStatsMapper: LinkAccessStatsMapper,
    private val clock: Clock,
) {

    private val hllBatchScript: DefaultRedisScript<List<*>> = DefaultRedisScript<List<*>>().apply {
        setScriptSource(ResourceScriptSource(ClassPathResource(HLL_PFCOUNT_BATCH_LUA)))
        setResultType(List::class.java)
    }

    @Autowired
    constructor(
        stringRedisTemplate: StringRedisTemplate,
        linkAccessStatsMapper: LinkAccessStatsMapper,
    ) : this(stringRedisTemplate, linkAccessStatsMapper, Clock.system(SHANGHAI_ZONE))

    fun findByShortUrls(fullShortUrls: List<String>?): Map<String, TodayStats> {
        if (fullShortUrls.isNullOrEmpty()) {
            return emptyMap()
        }

        val todayPvMap = findTodayPv(fullShortUrls)
        val version = (LocalDate.now(clock).toEpochDay() % 2).toInt()
        val joinedUrls = fullShortUrls.joinToString(",")
        val uvResults = executeHllCount(String.format(STATS_UV_PREFIX, version), joinedUrls)
        val uipResults = executeHllCount(String.format(STATS_UIP_PREFIX, version), joinedUrls)

        val result = HashMap<String, TodayStats>(fullShortUrls.size)
        for (index in fullShortUrls.indices) {
            val fullShortUrl = fullShortUrls[index]
            result[fullShortUrl] = TodayStats(
                todayPvMap.getOrDefault(fullShortUrl, 0),
                valueAt(uvResults, index),
                valueAt(uipResults, index),
            )
        }
        return result
    }

    private fun findTodayPv(fullShortUrls: List<String>): Map<String, Int> {
        return try {
            val today = Date.from(LocalDate.now(clock).atStartOfDay(SHANGHAI_ZONE).toInstant())
            val result = HashMap<String, Int>()
            for (each in linkAccessStatsMapper.listTodayPvByShortUrls(fullShortUrls, today)) {
                val fullShortUrl = each.fullShortUrl ?: continue
                result.merge(fullShortUrl, each.pv ?: 0) { a, b -> a + b }
            }
            result
        } catch (ex: Exception) {
            log.warn("Failed to batch get today's PV, returning zero values", ex)
            emptyMap()
        }
    }

    private fun executeHllCount(keyPrefix: String, joinedUrls: String): List<*> {
        return try {
            stringRedisTemplate.execute(hllBatchScript, listOf(keyPrefix), joinedUrls) ?: emptyList<Any?>()
        } catch (ex: Exception) {
            log.warn("Failed to batch get today's UV/UIP, returning zero values", ex)
            emptyList<Any?>()
        }
    }

    private fun valueAt(values: List<*>, index: Int): Int {
        if (index >= values.size) {
            return 0
        }
        val value = values[index]
        return if (value is Number) value.toInt() else 0
    }

    @JvmRecord
    data class TodayStats(val pv: Int, val uv: Int, val uip: Int)

    private companion object {
        val log: Logger = LoggerFactory.getLogger(LinkTodayStatsQuery::class.java)
        val SHANGHAI_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
        const val HLL_PFCOUNT_BATCH_LUA = "lua/hll_pfcount_batch.lua"
    }
}
