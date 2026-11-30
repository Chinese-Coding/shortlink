package dev.haotangyuan.shortlink.mq.consumer

import cn.hutool.core.util.StrUtil
import com.baomidou.mybatisplus.extension.kotlin.KtQueryWrapper
import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.LOCK_GID_UPDATE_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.STATS_HLL_DELTA_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.STATS_UIP_ACTIVE_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.STATS_UIP_HLL_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.STATS_UV_ACTIVE_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.STATS_UV_HLL_KEY
import dev.haotangyuan.shortlink.dao.entity.LinkAccessLogsDO
import dev.haotangyuan.shortlink.dao.entity.LinkAccessStatsDO
import dev.haotangyuan.shortlink.dao.entity.LinkBrowserStatsDO
import dev.haotangyuan.shortlink.dao.entity.LinkDeviceStatsDO
import dev.haotangyuan.shortlink.dao.entity.LinkFirstVisitDO
import dev.haotangyuan.shortlink.dao.entity.LinkGotoDO
import dev.haotangyuan.shortlink.dao.entity.LinkLocaleStatsDO
import dev.haotangyuan.shortlink.dao.entity.LinkNetworkStatsDO
import dev.haotangyuan.shortlink.dao.entity.LinkOsStatsDO
import dev.haotangyuan.shortlink.dao.mapper.LinkAccessLogsMapper
import dev.haotangyuan.shortlink.dao.mapper.LinkAccessStatsMapper
import dev.haotangyuan.shortlink.dao.mapper.LinkBrowserStatsMapper
import dev.haotangyuan.shortlink.dao.mapper.LinkDeviceStatsMapper
import dev.haotangyuan.shortlink.dao.mapper.LinkFirstVisitMapper
import dev.haotangyuan.shortlink.dao.mapper.LinkGotoMapper
import dev.haotangyuan.shortlink.dao.mapper.LinkLocaleStatsMapper
import dev.haotangyuan.shortlink.dao.mapper.LinkMapper
import dev.haotangyuan.shortlink.dao.mapper.LinkNetworkStatsMapper
import dev.haotangyuan.shortlink.dao.mapper.LinkOsStatsMapper
import dev.haotangyuan.shortlink.dto.biz.LinkStatsRecordDTO
import dev.haotangyuan.shortlink.toolkit.ipgeo.IpGeoClient
import jakarta.annotation.PostConstruct
import org.redisson.api.RedissonClient
import org.slf4j.LoggerFactory
import org.springframework.core.io.ClassPathResource
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.DefaultRedisScript
import org.springframework.scripting.support.ResourceScriptSource
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager

import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.concurrent.TimeUnit

/**
 * 短链接统计持久化（同步串行，DB 事务内）
 */
@Component
class LinkStatsSaver(
    private val linkMapper: LinkMapper,
    private val linkGotoMapper: LinkGotoMapper,
    private val redissonClient: RedissonClient,
    private val ipGeoClient: IpGeoClient,
    private val linkAccessStatsMapper: LinkAccessStatsMapper,
    private val linkLocaleStatsMapper: LinkLocaleStatsMapper,
    private val linkOsStatsMapper: LinkOsStatsMapper,
    private val linkBrowserStatsMapper: LinkBrowserStatsMapper,
    private val linkAccessLogsMapper: LinkAccessLogsMapper,
    private val linkDeviceStatsMapper: LinkDeviceStatsMapper,
    private val linkNetworkStatsMapper: LinkNetworkStatsMapper,
    private val linkFirstVisitMapper: LinkFirstVisitMapper,
    private val stringRedisTemplate: StringRedisTemplate,
) {

    private lateinit var hllCountAddDeltaScript: DefaultRedisScript<Long>

    // 本地 gid 缓存（1万条，10分钟过期），gid 变更是低频操作，缓存不一致通过乐观重试机制修正
    private val gidCache: Cache<String, String> = Caffeine.newBuilder()
        .maximumSize(10_000)
        .expireAfterWrite(10, TimeUnit.MINUTES)
        .build()

    @PostConstruct
    fun init() {
        hllCountAddDeltaScript = DefaultRedisScript<Long>().apply {
            setScriptSource(ResourceScriptSource(ClassPathResource(HLL_COUNT_ADD_DELTA_LUA)))
            resultType = Long::class.javaObjectType
        }
        log.info("LinkStatsSaver initialized")
    }

    // 失效本地 gid 缓存（当 gid 发生变更时由 LinkServiceImpl 调用）
    fun invalidateGidCache(fullShortUrl: String) {
        gidCache.invalidate(fullShortUrl)
        log.debug("Invalidated gid cache for: {}", fullShortUrl)
    }

    /**
     * 保存一次短链访问的明细和聚合统计。统计日期、小时和星期按上海时区从访问时间计算，
     * 访问时间缺失时使用当前时间。PV 固定加 1，UV 和 UIP 分别用访客标识和访问 IP
     * 在 Redis HyperLogLog 中计算近似去重增量。地区和运营商由访问 IP 查询得到。
     *
     * <ul>
     *     <li>首访记录保存短链和访客标识，首次插入时将本次访问标记为首访。</li>
     *     <li>访问明细保存短链、访客标识、访问 IP、浏览器、操作系统、设备、运营商、
     *         地区（国家、省、市）、首访标记和消息 ID。</li>
     *     <li>按短链和日期分别累加地区（含行政区划码）、操作系统、浏览器、设备和运营商的访问次数。</li>
     *     <li>按短链、日期、小时和星期累加 PV、UV、UIP，并更新短链主表的累计值。</li>
     * </ul>
     *
     * <p>数据库写入在同一事务内，访问明细的消息 ID 唯一键冲突会使事务回滚。
     * Redis 按消息 ID 暂存 UV 和 UIP 增量供重试复用，数据库提交后清理增量缓存。</p>
     *
     * @param statsRecord 本次访问的短链、访问时间、访客标识、访问 IP、浏览器、操作系统和设备
     * @param messageId   Redis Stream 消息 ID，用于数据库去重和 Redis 增量缓存
     */
    @Transactional(rollbackFor = [Exception::class])
    fun save(statsRecord: LinkStatsRecordDTO, messageId: String) {
        val fullShortUrl = checkNotNull(statsRecord.fullShortUrl)

        // 入口处转成 Instant，accessTime 缺失时回退为当前时刻
        val accessTime = statsRecord.accessTime?.toInstant() ?: Instant.now()

        val zoned = accessTime.atZone(STATS_ZONE)
        val localDate = zoned.toLocalDate()

        // 只有写库的统计日期需要 Date，在这里转回去
        val statsDate = Date.from(localDate.atStartOfDay(STATS_ZONE).toInstant())

        // 访问日期的 epochDay 对 2 取余，用于区分昨天还是今天
        val v = (localDate.toEpochDay() % 2).toInt()

        // 好多地方用了, 提到前面来
        val visitorId = checkNotNull(statsRecord.visitorId)
        val uip = checkNotNull(statsRecord.uip)

        // 计算 UV delta (UV 的增量)
        val uvKey = String.format(STATS_UV_HLL_KEY, v, fullShortUrl)
        val uvActiveKey = String.format(STATS_UV_ACTIVE_KEY, v)
        val uvDeltaKey = String.format(STATS_HLL_DELTA_KEY, messageId, "uv")
        val uvDelta = stringRedisTemplate.execute(
            hllCountAddDeltaScript,
            listOf(uvKey, uvActiveKey, uvDeltaKey), // KEYS[1..<3]
            visitorId,
            fullShortUrl,
            HLL_TTL_SECONDS.toString(),
            HLL_DELTA_TTL_SECONDS.toString(),
        )

        // 计算 UIP delta (UIP 的增量)
        val uipKey = String.format(STATS_UIP_HLL_KEY, v, fullShortUrl)
        val uipActiveKey = String.format(STATS_UIP_ACTIVE_KEY, v)
        val uipDeltaKey = String.format(STATS_HLL_DELTA_KEY, messageId, "uip")
        val uipDelta = stringRedisTemplate.execute(
            hllCountAddDeltaScript,
            listOf(uipKey, uipActiveKey, uipDeltaKey),
            uip,
            fullShortUrl,
            HLL_TTL_SECONDS.toString(),
            HLL_DELTA_TTL_SECONDS.toString(),
        )

        // 查询 IP 地理位置
        val geoInfo = ipGeoClient.query(uip)

        // 1. 首访判定（判重表）
        var isFirstVisit = false
        if (StrUtil.isNotBlank(visitorId)) {
            val affected = linkFirstVisitMapper.insertIgnore(
                LinkFirstVisitDO.builder()
                    .fullShortUrl(fullShortUrl)
                    .visitorId(visitorId)
                    .build()
            )
            isFirstVisit = affected > 0
        }

        // 2. 访问日志（messageId 唯一键兜底重复消费）
        val locale = listOf(geoInfo.country, geoInfo.province, geoInfo.city)
            .filter { StrUtil.isNotBlank(it) }
            .joinToString("-")
            .ifBlank { null }
        linkAccessLogsMapper.insert(
            LinkAccessLogsDO.builder()
                .fullShortUrl(fullShortUrl)
                .visitorId(visitorId)
                .ip(uip)
                .browser(statsRecord.browser)
                .os(statsRecord.os)
                .network(geoInfo.isp)
                .device(statsRecord.device)
                .locale(locale)
                .firstFlag(isFirstVisit)
                .messageId(messageId)
                .build()
        )

        val uvDeltaInt = uvDelta?.toInt() ?: 0
        val uipDeltaInt = uipDelta?.toInt() ?: 0

        // 3. 地区统计
        linkLocaleStatsMapper.shortLinkLocaleStats(
            LinkLocaleStatsDO.builder()
                .fullShortUrl(fullShortUrl)
                .date(statsDate)
                .cnt(1)
                .province(geoInfo.province)
                .city(geoInfo.city)
                .adcode(geoInfo.adcode)
                .country(geoInfo.country)
                .build()
        )

        // 4. 操作系统统计
        linkOsStatsMapper.shortLinkOsStats(
            LinkOsStatsDO.builder()
                .os(statsRecord.os)
                .cnt(1)
                .fullShortUrl(fullShortUrl)
                .date(statsDate)
                .build()
        )

        // 5. 浏览器统计
        linkBrowserStatsMapper.shortLinkBrowserStats(
            LinkBrowserStatsDO.builder()
                .browser(statsRecord.browser)
                .cnt(1)
                .fullShortUrl(fullShortUrl)
                .date(statsDate)
                .build()
        )

        // 6. 设备统计
        linkDeviceStatsMapper.shortLinkDeviceStats(
            LinkDeviceStatsDO.builder()
                .device(statsRecord.device)
                .cnt(1)
                .fullShortUrl(fullShortUrl)
                .date(statsDate)
                .build()
        )

        // 7. 网络统计
        linkNetworkStatsMapper.shortLinkNetworkStats(
            LinkNetworkStatsDO.builder()
                .network(geoInfo.isp)
                .cnt(1)
                .fullShortUrl(fullShortUrl)
                .date(statsDate)
                .build()
        )

        // 8. 访问统计（PV/UV/UIP）
        linkAccessStatsMapper.shortLinkAccessStats(
            LinkAccessStatsDO.builder()
                .pv(1)
                .uv(uvDeltaInt)
                .uip(uipDeltaInt)
                .hour(zoned.hour)
                .weekday(zoned.dayOfWeek.value)
                .fullShortUrl(fullShortUrl)
                .date(statsDate)
                .build()
        )

        // 9. 更新 link 表统计
        updateLinkAgg(fullShortUrl, uvDeltaInt, uipDeltaInt)
        cleanupDeltaKeysAfterCommit(listOf(uvDeltaKey, uipDeltaKey))
    }

    private fun cleanupDeltaKeysAfterCommit(deltaKeys: List<String>) {
        val cleanup = Runnable {
            try {
                stringRedisTemplate.delete(deltaKeys)
            } catch (ex: Exception) {
                log.warn("Failed to clean HLL delta keys after commit: {}", ex.message)
            }
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
                override fun afterCommit() {
                    cleanup.run()
                }
            })
        } else {
            cleanup.run()
        }
    }

    // 乐观更新 + 回源重试
    private fun updateLinkAgg(fullShortUrl: String, uvDelta: Int, uipDelta: Int) {
        val cachedGid = gidCache.getIfPresent(fullShortUrl)
        if (cachedGid != null) {
            val affected = linkMapper.incrementStats(cachedGid, fullShortUrl, 1, uvDelta, uipDelta)
            if (affected > 0) {
                return
            }
            gidCache.invalidate(fullShortUrl)
        }
        incrementStatsWithReadLock(fullShortUrl, uvDelta, uipDelta)
    }

    // 读锁保护：查询 gid + incrementStats
    private fun incrementStatsWithReadLock(fullShortUrl: String, uvDelta: Int, uipDelta: Int) {
        val readWriteLock = redissonClient.getReadWriteLock(String.format(LOCK_GID_UPDATE_KEY, fullShortUrl))
        val rLock = readWriteLock.readLock()
        rLock.lock()
        try {
            val linkGotoDO = linkGotoMapper.selectOne(
                KtQueryWrapper(LinkGotoDO::class.java).eq(LinkGotoDO::fullShortUrl, fullShortUrl)
            )
            if (linkGotoDO == null) {
                log.warn("Link not found: {}", fullShortUrl)
                return
            }
            val gid = checkNotNull(linkGotoDO.gid)
            gidCache.put(fullShortUrl, gid)
            val affected = linkMapper.incrementStats(gid, fullShortUrl, 1, uvDelta, uipDelta)
            if (affected == 0) {
                log.warn("incrementStats affected 0, link deleted or gid changed: {}", fullShortUrl)
            }
        } finally {
            rLock.unlock()
        }
    }

    companion object {
        private val log = LoggerFactory.getLogger(LinkStatsSaver::class.java)

        private const val HLL_COUNT_ADD_DELTA_LUA = "lua/hll_count_add_delta.lua"
        private const val HLL_TTL_SECONDS = 86_400
        private const val HLL_DELTA_TTL_SECONDS = 7 * 86_400
        private val STATS_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
    }
}
