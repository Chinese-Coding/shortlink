package dev.haotangyuan.shortlink.service.impl

import cn.hutool.core.bean.BeanUtil
import cn.hutool.core.collection.CollUtil
import cn.hutool.core.lang.UUID
import cn.hutool.core.text.StrBuilder
import cn.hutool.core.util.StrUtil
import com.alibaba.fastjson2.JSON
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper
import com.baomidou.mybatisplus.core.metadata.IPage
import com.baomidou.mybatisplus.extension.kotlin.KtQueryWrapper
import com.baomidou.mybatisplus.extension.kotlin.KtUpdateWrapper
import com.baomidou.mybatisplus.extension.plugins.pagination.Page
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl
import com.github.benmanes.caffeine.cache.Cache
import dev.haotangyuan.shortlink.common.biz.user.GroupOwnershipVerifier
import dev.haotangyuan.shortlink.common.biz.user.UserContext
import dev.haotangyuan.shortlink.common.bloom.RedisBloomFilter
import dev.haotangyuan.shortlink.common.config.GotoDomainWhiteListConfiguration
import dev.haotangyuan.shortlink.common.config.RedirectCacheEntry
import dev.haotangyuan.shortlink.common.constant.LinkConstant.Companion.VISITOR_COOKIE_MAX_AGE_SECONDS
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.BANNED_GID_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.GOTO_IS_NULL_SHORT_LINK_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.GOTO_SHORT_LINK_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.LOCK_GID_UPDATE_KEY
import dev.haotangyuan.shortlink.common.constant.UserConstant.Companion.PUBLIC_GID
import dev.haotangyuan.shortlink.common.constant.UserConstant.Companion.PUBLIC_USERNAME
import dev.haotangyuan.shortlink.common.convention.exception.ClientException
import dev.haotangyuan.shortlink.common.convention.exception.ServiceException
import dev.haotangyuan.shortlink.common.enums.ValidDateTypeEnum
import dev.haotangyuan.shortlink.dao.entity.LinkDO
import dev.haotangyuan.shortlink.dao.entity.LinkGotoDO
import dev.haotangyuan.shortlink.dao.mapper.LinkAccessStatsMapper
import dev.haotangyuan.shortlink.dao.mapper.LinkGotoMapper
import dev.haotangyuan.shortlink.dao.mapper.LinkMapper
import dev.haotangyuan.shortlink.dto.biz.LinkStatsRecordDTO
import dev.haotangyuan.shortlink.dto.req.LinkBatchCreateReqDTO
import dev.haotangyuan.shortlink.dto.req.LinkCreateReqDTO
import dev.haotangyuan.shortlink.dto.req.LinkPageReqDTO
import dev.haotangyuan.shortlink.dto.req.LinkUpdateReqDTO
import dev.haotangyuan.shortlink.mq.consumer.LinkStatsSaver
import dev.haotangyuan.shortlink.mq.producer.LinkStatsSaveProducer
import dev.haotangyuan.shortlink.service.LinkService
import dev.haotangyuan.shortlink.toolkit.LinkUtil
import dev.haotangyuan.shortlink.toolkit.ShortCodeUtil
import dev.haotangyuan.shortlink.vo.GroupLinkCountQueryVO
import dev.haotangyuan.shortlink.vo.LinkBaseInfoVO
import dev.haotangyuan.shortlink.vo.LinkBatchCreateVO
import dev.haotangyuan.shortlink.vo.LinkCreateVO
import dev.haotangyuan.shortlink.vo.LinkPageVO
import jakarta.servlet.ServletRequest
import jakarta.servlet.ServletResponse
import jakarta.servlet.http.Cookie
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.redisson.api.RedissonClient
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.dao.DuplicateKeyException
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.types.Expiration
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.transaction.support.TransactionTemplate
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.Collections
import java.util.Date
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.ReentrantLock
import java.util.stream.Collectors

/**
 * 短链接接口实现层
 *
 * @author: haotangyuan
 */
@Service
class LinkServiceImpl(
    private val shortUriCreateCachePenetrationBloomFilter: RedisBloomFilter,
    private val linkGotoMapper: LinkGotoMapper,
    private val stringRedisTemplate: StringRedisTemplate,
    private val redissonClient: RedissonClient,
    private val linkAccessStatsMapper: LinkAccessStatsMapper,
    private val linkTodayStatsQuery: LinkTodayStatsQuery,
    private val gotoDomainWhiteListConfiguration: GotoDomainWhiteListConfiguration,
    private val linkStatsSaveProducer: LinkStatsSaveProducer,
    private val linkStatsSaver: LinkStatsSaver,
    private val groupOwnershipService: GroupOwnershipVerifier,
    private val linkUtil: LinkUtil,
    // 本地每键互斥锁缓存（避免跳转路径使用分布式锁）
    private val redirectLockCache: Cache<String, ReentrantLock>,
    // 短链接跳转目标 URL 本地缓存（减少 Redis 网络往返）
    private val redirectCache: Cache<String, RedirectCacheEntry>,
    private val transactionTemplate: TransactionTemplate,
) : ServiceImpl<LinkMapper, LinkDO>(), LinkService {

    @field:Value($$"${short-link.domain.default}")
    private lateinit var createLinkDefaultDomain: String

    /** 返回给前端的短链接协议，部署了 HTTPS 时配置为 https */
    @field:Value($$"${short-link.domain.scheme:http}")
    private var shortLinkScheme: String = "http"

    /**
     * 创建短链接，依次校验分组和请求参数、生成短码并写入详情和路由记录。
     * 两张表在同一事务内写入，事务提交后预热 Redis 跳转缓存。
     */
    @Transactional(rollbackFor = [Exception::class])
    override fun createLink(linkCreateReqDTO: LinkCreateReqDTO): LinkCreateVO {
        // 匿名请求在用户上下文中标记为 public，强制归入公共分组。
        val currentUsername = UserContext.getUsername()
        if (currentUsername == PUBLIC_USERNAME) {
            linkCreateReqDTO.gid = PUBLIC_GID
        } else {
            // 先从 Redis 检查分组归属，缓存未命中时查库确认分组属于当前用户且未删除。
            groupOwnershipService.assertOwnedByCurrentUser(
                linkCreateReqDTO.gid ?: throw ClientException("分组标识为空")
            )
        }

        // 校验公开 HTTP(S) 地址、URL 和描述长度，以及启用时的域名白名单。
        verificationWhitelist(linkCreateReqDTO.originUrl)
        // 空地址已被上面的校验拒绝，这里仅为取得非空类型。
        val originUrl = linkCreateReqDTO.originUrl ?: throw ClientException("跳转链接填写错误")
        validateDescription(linkCreateReqDTO.describe)

        // 创建类型缺省为 0。链接统一使用自定义有效期，默认一天，最长三天。
        // 请求指定的过期时间必须晚于当前时间。
        if (linkCreateReqDTO.createdType == null) {
            linkCreateReqDTO.createdType = 0
        }
        linkCreateReqDTO.validDateType = ValidDateTypeEnum.CUSTOM.type
        linkCreateReqDTO.validDate = normalizeValidDate(linkCreateReqDTO.validDate)

        // 从 Redis 分配给当前实例的号段中取序号，经仿射变换和 Base62 编码得到定长短码。
        val shortCode = ShortCodeUtil.next()
        val fullShortUrl = StrBuilder.create(createLinkDefaultDomain)
            .append("/")
            .append(shortCode)
            .toString()
        // t_link 按 gid 分片，保存跳转地址、有效期和初始统计值等详情。
        val shortLinkDO = LinkDO(
            domain = createLinkDefaultDomain,
            originUrl = linkCreateReqDTO.originUrl,
            gid = linkCreateReqDTO.gid,
            createdType = linkCreateReqDTO.createdType,
            validDateType = linkCreateReqDTO.validDateType,
            validDate = linkCreateReqDTO.validDate,
            describe = linkCreateReqDTO.describe,
            shortUri = shortCode,
            enableStatus = 0,
            totalPv = 0,
            totalUv = 0,
            totalUip = 0,
            delTime = 0L,
            fullShortUrl = fullShortUrl,
            favicon = linkUtil.getFavicon(linkCreateReqDTO.originUrl),
        )
        // t_link_goto 按完整短链分片。跳转缓存未命中时，先查出 gid，再定位详情分片。
        val linkGotoDO = LinkGotoDO(fullShortUrl = fullShortUrl, gid = linkCreateReqDTO.gid)
        // 任一条记录写入失败都会使创建事务回滚。
        try {
            if (baseMapper.insert(shortLinkDO) < 1 || linkGotoMapper.insert(linkGotoDO) < 1) {
                throw ServiceException("短链接创建失败，请稍后重试")
            }
        } catch (_: DuplicateKeyException) {
            // 唯一键冲突时补齐布隆过滤器（重复加入没有影响），并结束本次创建。
            shortUriCreateCachePenetrationBloomFilter.add(fullShortUrl)
            throw ServiceException("短链接：%s 生成重复".format(fullShortUrl))
        }
        // 布隆过滤器用于跳转时过滤明显不存在的短链。
        shortUriCreateCachePenetrationBloomFilter.add(fullShortUrl)
        // 事务提交后写入跳转映射并清理空值缓存。预热失败仅记录日志。
        warmRedirectCacheAfterCommit(fullShortUrl, originUrl, linkCreateReqDTO.validDate)
        return LinkCreateVO(
            fullShortUrl = "$shortLinkScheme://" + shortLinkDO.fullShortUrl,
            originUrl = linkCreateReqDTO.originUrl,
            gid = linkCreateReqDTO.gid,
        )
    }

    @Transactional(rollbackFor = [Exception::class])
    override fun updateLink(linkUpdateReqDTO: LinkUpdateReqDTO) {
        val fullShortUrl = normalizeFullShortUrl(linkUpdateReqDTO.fullShortUrl)
        linkUpdateReqDTO.fullShortUrl = fullShortUrl
        linkUpdateReqDTO.validDateType = ValidDateTypeEnum.CUSTOM.type
        linkUpdateReqDTO.validDate = normalizeValidDate(linkUpdateReqDTO.validDate)
        validateDescription(linkUpdateReqDTO.describe)
        // 鉴权：旧、新分组均需属于当前用户
        groupOwnershipService.assertOwnedByCurrentUser(
            linkUpdateReqDTO.originGid ?: throw ClientException("分组标识为空")
        )
        groupOwnershipService.assertOwnedByCurrentUser(linkUpdateReqDTO.gid ?: throw ClientException("分组标识为空"))
        verificationWhitelist(linkUpdateReqDTO.originUrl)
        val queryWrapper = KtQueryWrapper(LinkDO::class.java)
            .eq(LinkDO::gid, linkUpdateReqDTO.originGid)
            .eq(LinkDO::fullShortUrl, linkUpdateReqDTO.fullShortUrl)
            .eq(LinkDO::delFlag, 0)
            .eq(LinkDO::enableStatus, 0)
        val hasLinkDO = baseMapper.selectOne(queryWrapper) ?: throw ClientException("短链接记录不存在")
        if (hasLinkDO.gid == linkUpdateReqDTO.gid) {
            val updateWrapper = KtUpdateWrapper(LinkDO::class.java)
                .eq(LinkDO::fullShortUrl, linkUpdateReqDTO.fullShortUrl)
                .eq(LinkDO::gid, linkUpdateReqDTO.gid)
                .eq(LinkDO::delFlag, 0)
                .eq(LinkDO::enableStatus, 0)
                .set(linkUpdateReqDTO.validDateType == ValidDateTypeEnum.PERMANENT.type, LinkDO::validDate, null)
            val linkDO = LinkDO(
                domain = hasLinkDO.domain,
                shortUri = hasLinkDO.shortUri,
                favicon = if (linkUpdateReqDTO.originUrl == hasLinkDO.originUrl) hasLinkDO.favicon
                else linkUtil.getFavicon(linkUpdateReqDTO.originUrl),
                createdType = hasLinkDO.createdType,
                gid = linkUpdateReqDTO.gid,
                originUrl = linkUpdateReqDTO.originUrl,
                describe = linkUpdateReqDTO.describe,
                validDateType = linkUpdateReqDTO.validDateType,
                validDate = linkUpdateReqDTO.validDate,
            )
            if (baseMapper.update(linkDO, updateWrapper) < 1) {
                throw ClientException("短链接更新失败，请刷新后重试")
            }
        } else {
            val readWriteLock =
                redissonClient.getReadWriteLock(LOCK_GID_UPDATE_KEY.format(linkUpdateReqDTO.fullShortUrl))
            val rLock = readWriteLock.writeLock()
            rLock.lock()
            try {
                val linkUpdateWrapper = KtUpdateWrapper(LinkDO::class.java)
                    .eq(LinkDO::fullShortUrl, linkUpdateReqDTO.fullShortUrl)
                    .eq(LinkDO::gid, hasLinkDO.gid)
                    .eq(LinkDO::delFlag, 0)
                    .eq(LinkDO::delTime, 0L)
                    .eq(LinkDO::enableStatus, 0)
                val delLinkDO = LinkDO(
                    delTime = System.currentTimeMillis(),
                )
                delLinkDO.delFlag = 1
                if (baseMapper.update(delLinkDO, linkUpdateWrapper) < 1) {
                    throw ClientException("短链接更新失败，请刷新后重试")
                }
                val linkDO = LinkDO(
                    domain = hasLinkDO.domain,
                    originUrl = linkUpdateReqDTO.originUrl,
                    gid = linkUpdateReqDTO.gid,
                    createdType = hasLinkDO.createdType,
                    validDateType = linkUpdateReqDTO.validDateType,
                    validDate = linkUpdateReqDTO.validDate,
                    describe = linkUpdateReqDTO.describe,
                    shortUri = hasLinkDO.shortUri,
                    enableStatus = hasLinkDO.enableStatus,
                    totalPv = hasLinkDO.totalPv,
                    totalUv = hasLinkDO.totalUv,
                    totalUip = hasLinkDO.totalUip,
                    fullShortUrl = hasLinkDO.fullShortUrl,
                    favicon = if (linkUpdateReqDTO.originUrl == hasLinkDO.originUrl) hasLinkDO.favicon
                    else linkUtil.getFavicon(linkUpdateReqDTO.originUrl),
                    delTime = 0L,
                )
                // 换分组是删旧插新，要带上原创建时间，否则自动填充会写成当前时间
                linkDO.createTime = hasLinkDO.createTime
                if (baseMapper.insert(linkDO) < 1) {
                    throw ClientException("短链接更新失败，请稍后重试")
                }
                val linkGotoUpdateWrapper = UpdateWrapper<LinkGotoDO>()
                linkGotoUpdateWrapper
                    .eq("full_short_url", linkUpdateReqDTO.fullShortUrl)
                    .eq("gid", hasLinkDO.gid)
                    .set("gid", linkUpdateReqDTO.gid)
                if (linkGotoMapper.update(null, linkGotoUpdateWrapper) < 1) {
                    throw ClientException("短链接路由记录不存在")
                }

                // 失效 gid 缓存
                linkStatsSaver.invalidateGidCache(fullShortUrl)
            } finally {
                rLock.unlock()
            }
        }
        if (hasLinkDO.validDateType != linkUpdateReqDTO.validDateType ||
            hasLinkDO.validDate != linkUpdateReqDTO.validDate ||
            hasLinkDO.originUrl != linkUpdateReqDTO.originUrl
        ) {
            // 删除 Redis 缓存
            stringRedisTemplate.delete(GOTO_SHORT_LINK_KEY.format(linkUpdateReqDTO.fullShortUrl))
            // 删除本地 Caffeine 缓存
            redirectCache.invalidate(fullShortUrl)
            val currentDate = Date()
            val oldValidDate = hasLinkDO.validDate
            if (oldValidDate != null && oldValidDate.before(currentDate)) {
                val newValidDate = linkUpdateReqDTO.validDate
                if (linkUpdateReqDTO.validDateType == ValidDateTypeEnum.PERMANENT.type ||
                    (newValidDate != null && newValidDate.after(currentDate))
                ) {
                    stringRedisTemplate.delete(GOTO_IS_NULL_SHORT_LINK_KEY.format(linkUpdateReqDTO.fullShortUrl))
                }
            }
        }
    }

    override fun pageLink(linkPageReqDTO: LinkPageReqDTO): IPage<LinkPageVO> {
        // 鉴权：校验分组归属
        groupOwnershipService.assertOwnedByCurrentUser(linkPageReqDTO.gid ?: throw ClientException("分组标识为空"))
        val page = Page<LinkDO>(linkPageReqDTO.current, linkPageReqDTO.size)
        val resultPage = baseMapper.pageLink(page, linkPageReqDTO)

        val fullShortUrls = resultPage.records.mapNotNull { it.fullShortUrl }
        val todayStatsMap = linkTodayStatsQuery.findByShortUrls(fullShortUrls)

        return resultPage.convert { each ->
            val bean = BeanUtil.toBean(each, LinkPageVO::class.java)
            bean.domain = "$shortLinkScheme://" + bean.domain

            val todayStats = todayStatsMap[each.fullShortUrl]
            if (todayStats != null) {
                bean.todayPv = todayStats.pv
                bean.todayUv = todayStats.uv
                bean.todayUip = todayStats.uip
            } else {
                bean.todayPv = 0
                bean.todayUv = 0
                bean.todayUip = 0
            }

            bean
        }
    }

    override fun listGroupLinkCount(gidList: List<String>): List<GroupLinkCountQueryVO> {
        // 鉴权：校验分组列表归属
        groupOwnershipService.assertAllOwnedByCurrentUser(gidList)
        if (CollUtil.isEmpty(gidList)) {
            return Collections.emptyList()
        }
        val groupStats = baseMapper.listGroupLinkCount(gidList)
        val shanghaiZone = ZoneId.of("Asia/Shanghai")
        val today = Date.from(LocalDate.now(shanghaiZone).atStartOfDay(shanghaiZone).toInstant())
        val todayPvByGroup = linkAccessStatsMapper.listTodayPvByGroups(gidList, today).stream()
            .collect(
                Collectors.toMap(
                    { it.gid },
                    { it.todayPv ?: 0L },
                ),
            )
        groupStats.forEach { each -> each.todayPv = todayPvByGroup.getOrDefault(each.gid, 0L) }
        return groupStats
    }

    @Throws(IOException::class)
    override fun restoreUrl(shortUri: String, request: ServletRequest, response: ServletResponse) {
        // 拼接出完整的短链接
        val serverName = request.serverName
        val port = request.serverPort
        val serverPort = if (port != 80) ":$port" else ""
        val fullShortUrl = StrBuilder.create(serverName)
            .append(serverPort)
            .append("/")
            .append(shortUri)
            .toString()

        // 1. 优先查询本地 Caffeine 缓存（条目过了短链接有效期会被 Caffeine 自动移除）
        var originalLink: String? = redirectCache.getIfPresent(fullShortUrl)?.originUrl
        if (originalLink != null && StrUtil.isNotBlank(originalLink)) {
            doRedirect(originalLink, fullShortUrl, request, response)
            return
        }
        // 2. 查询 Redis 缓存
        originalLink = getRedirectFromRedis(fullShortUrl)
        if (originalLink != null) {
            doRedirect(originalLink, fullShortUrl, request, response)
            return
        }
        val contains = shortUriCreateCachePenetrationBloomFilter.contains(fullShortUrl)
        if (!contains) {
            doNotFound(response)
            return
        }
        var gotoIsNullShortLink: String? =
            stringRedisTemplate.opsForValue().get(GOTO_IS_NULL_SHORT_LINK_KEY.format(fullShortUrl))
        if (StrUtil.isNotBlank(gotoIsNullShortLink)) {
            doNotFound(response)
            return
        }
        // 本地每键互斥：使用 Caffeine 管理 ReentrantLock，避免跳转路径使用分布式锁导致尾延迟放大
        val lock = requireNotNull(redirectLockCache.get(fullShortUrl) { ReentrantLock() }) { "本地锁创建失败" }
        lock.lock()
        try {
            // 双重检查：先查本地缓存
            originalLink = redirectCache.getIfPresent(fullShortUrl)?.originUrl
            if (originalLink != null && StrUtil.isNotBlank(originalLink)) {
                doRedirect(originalLink, fullShortUrl, request, response)
                return
            }
            // 双重检查：再查 Redis
            originalLink = getRedirectFromRedis(fullShortUrl)
            if (originalLink != null) {
                doRedirect(originalLink, fullShortUrl, request, response)
                return
            }
            gotoIsNullShortLink =
                stringRedisTemplate.opsForValue().get(GOTO_IS_NULL_SHORT_LINK_KEY.format(fullShortUrl))
            if (StrUtil.isNotBlank(gotoIsNullShortLink)) {
                doNotFound(response)
                return
            }
            val linkGotoQueryWrapper = KtQueryWrapper(LinkGotoDO::class.java)
                .eq(LinkGotoDO::fullShortUrl, fullShortUrl)
            val linkGotoDO = linkGotoMapper.selectOne(linkGotoQueryWrapper)
            if (linkGotoDO == null) {
                stringRedisTemplate.opsForValue()
                    .set(GOTO_IS_NULL_SHORT_LINK_KEY.format(fullShortUrl), "-", Expiration.from(30, TimeUnit.MINUTES))
                doNotFound(response)
                return
            }
            // 所有者被封禁：不跳转，也不写空值缓存，解封后无需清理即可恢复。
            // 封禁时已清掉该用户链接的跳转缓存，所以被封链接的请求一定会走到这里。
            if (stringRedisTemplate.opsForSet().isMember(BANNED_GID_KEY, linkGotoDO.gid) == true) {
                doNotFound(response)
                return
            }
            val queryWrapper = KtQueryWrapper(LinkDO::class.java)
                .eq(LinkDO::gid, linkGotoDO.gid)
                .eq(LinkDO::fullShortUrl, fullShortUrl)
                .eq(LinkDO::delFlag, 0)
                .eq(LinkDO::enableStatus, 0)
            val linkDO = baseMapper.selectOne(queryWrapper)
            val linkValidDate = linkDO?.validDate
            val targetUrl = linkDO?.originUrl
            // 记录不存在、已过期或缺少跳转地址时，一律按空值缓存处理。
            if (linkDO == null || targetUrl == null || (linkValidDate != null && linkValidDate.before(Date()))) {
                stringRedisTemplate.opsForValue()
                    .set(GOTO_IS_NULL_SHORT_LINK_KEY.format(fullShortUrl), "-", Expiration.from(30, TimeUnit.MINUTES))
                doNotFound(response)
                return
            }
            val cacheValidMillis = LinkUtil.getLinkCacheValidTime(linkValidDate)
            stringRedisTemplate.opsForValue().set(
                GOTO_SHORT_LINK_KEY.format(fullShortUrl),
                targetUrl,
                Expiration.from(cacheValidMillis, TimeUnit.MILLISECONDS)
            )
            // 本地条目和 Redis 用同一个截止时间
            redirectCache.put(fullShortUrl, RedirectCacheEntry(targetUrl, System.currentTimeMillis() + cacheValidMillis))
            doRedirect(targetUrl, fullShortUrl, request, response)
        } finally {
            lock.unlock()
        }
    }

    override fun batchCreateLink(linkBatchCreateReqDTO: LinkBatchCreateReqDTO): LinkBatchCreateVO {
        val originUrls = linkBatchCreateReqDTO.originUrls
        if (originUrls.isNullOrEmpty()) {
            throw ClientException("批量创建链接不能为空")
        }
        if (originUrls.size > MAX_BATCH_CREATE_SIZE) {
            throw ClientException("单次最多创建 %d 条短链接".format(MAX_BATCH_CREATE_SIZE))
        }
        if (originUrls.any { StrUtil.isBlank(it) }) {
            throw ClientException("原始链接不能为空")
        }
        val describes = linkBatchCreateReqDTO.describes
        val result = ArrayList<LinkBaseInfoVO>()
        for (i in originUrls.indices) {
            val shortLinkCreateReqDTO = BeanUtil.toBean(linkBatchCreateReqDTO, LinkCreateReqDTO::class.java)
            shortLinkCreateReqDTO.originUrl = originUrls[i]
            val desc = if (describes != null && i < describes.size) describes[i] else null
            shortLinkCreateReqDTO.describe = desc
            try {
                val shortLink = transactionTemplate.execute { createLink(shortLinkCreateReqDTO) }
                val linkBaseInfoRespDTO = LinkBaseInfoVO(
                    fullShortUrl = shortLink.fullShortUrl,
                    originUrl = shortLink.originUrl,
                    describe = desc,
                )
                result.add(linkBaseInfoRespDTO)
            } catch (ex: Exception) {
                logger.warn("批量创建第 {} 项失败，异常类型={}", i + 1, ex.javaClass.simpleName)
            }
        }
        return LinkBatchCreateVO(
            total = result.size,
            baseLinkInfos = result,
        )
    }

    /**
     * 读 Redis 跳转缓存，命中时写回本地缓存。
     * Redis 的 TTL 等于短链接剩余有效期，用它作为本地条目的截止时间，保证本地缓存不比 Redis 活得久。
     */
    private fun getRedirectFromRedis(fullShortUrl: String): String? {
        val key = GOTO_SHORT_LINK_KEY.format(fullShortUrl)
        val originalLink = stringRedisTemplate.opsForValue().get(key)
        if (originalLink.isNullOrBlank()) {
            return null
        }
        // 返回 -2 表示读完值后键刚好过期，-1 表示没有 TTL（写入时总会带 TTL，正常不会出现）；这两种都不写本地缓存
        val ttlMillis = stringRedisTemplate.getExpire(key, TimeUnit.MILLISECONDS)
        if (ttlMillis > 0) {
            redirectCache.put(fullShortUrl, RedirectCacheEntry(originalLink, System.currentTimeMillis() + ttlMillis))
        }
        return originalLink
    }

    private fun normalizeValidDate(validDate: Date?): Date {
        val now = ZonedDateTime.now().truncatedTo(ChronoUnit.MILLIS)
        if (validDate == null) {
            return Date.from(now.plusDays(1).toInstant())
        }
        if (validDate.time <= now.toInstant().toEpochMilli()) {
            throw ClientException("有效期必须晚于当前时间")
        }
        val maxValidDate = Date.from(now.plusDays(3).toInstant())
        return if (validDate.after(maxValidDate)) maxValidDate else validDate
    }

    private fun validateDescription(description: String?) {
        if (description != null && description.length > 1024) {
            throw ClientException("短链接描述不能超过 1024 个字符")
        }
    }

    private fun warmRedirectCacheAfterCommit(fullShortUrl: String, originUrl: String, validDate: Date?) {
        val warmCache = Runnable {
            try {
                stringRedisTemplate.opsForValue().set(
                    GOTO_SHORT_LINK_KEY.format(fullShortUrl),
                    originUrl,
                    Expiration.milliseconds(LinkUtil.getLinkCacheValidTime(validDate))
                )
                stringRedisTemplate.delete(GOTO_IS_NULL_SHORT_LINK_KEY.format(fullShortUrl))
            } catch (ex: Exception) {
                logger.warn("Warm redirect cache after create failed, fullShortUrl={}", fullShortUrl, ex)
            }
        }
        // 如果同步事务已经启动, 就等事务成功后再调用
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
                override fun afterCommit() {
                    warmCache.run()
                }
            })
        } else {
            warmCache.run()
        }
    }

    /**
     * 确定本次访问的浏览器访客 ID，并组装供 doRedirect 入队的统计记录。
     */
    private fun buildLinkStatsRecordAndSetUser(
        fullShortUrl: String, request: ServletRequest, response: ServletResponse
    ): LinkStatsRecordDTO {
        val httpRequest = request as HttpServletRequest
        val cookies = httpRequest.cookies
        // Cookie 查找和生成都在当前请求线程执行，使用可变容器让 Lambda 保存访客 ID。
        val visitorId = AtomicReference<String>()
        // 缺少 visitorId Cookie 时生成 UUID，通过响应发给浏览器，最长保留 3 个月。
        val addResponseCookieTask = Runnable {
            visitorId.set(UUID.fastUUID().toString())
            val visitorCookie = Cookie("visitorId", visitorId.get())
            visitorCookie.maxAge = VISITOR_COOKIE_MAX_AGE_SECONDS
            // 路径使用当前短链的路径，例如 /Ab123x，实现按短链识别访客。
            visitorCookie.path = StrUtil.sub(fullShortUrl, fullShortUrl.indexOf("/"), fullShortUrl.length)
            (response as HttpServletResponse).addCookie(visitorCookie)
        }
        // 复用请求中的第一个 visitorId Cookie，保留原有有效期。
        if (!cookies.isNullOrEmpty()) {
            val existingVisitorId = cookies.firstOrNull { each -> each.name == "visitorId" }?.value
            if (existingVisitorId != null) {
                visitorId.set(existingVisitorId)
            } else {
                addResponseCookieTask.run()
            }
        } else {
            addResponseCookieTask.run()
        }
        // 访客 ID 用于 UV 去重，uip 保存本次请求 IP，同时采集访问环境和时间。
        val uip = LinkUtil.getActualIp(httpRequest)
        val os = LinkUtil.getOs(httpRequest)
        val browser = LinkUtil.getBrowser(httpRequest)
        val device = LinkUtil.getDevice(httpRequest)
        return LinkStatsRecordDTO(
            fullShortUrl = fullShortUrl,
            visitorId = visitorId.get(),
            uip = uip,
            os = os,
            browser = browser,
            device = device,
            accessTime = Date(),
        )
    }

    override fun linkStats(linkStatsRecordDTO: LinkStatsRecordDTO) {
        val producerMap = HashMap<String, String>()
        // todo: 直接这么写, 而不商定一个变量去存储, 这样好吗?
        producerMap["statsRecord"] = JSON.toJSONString(linkStatsRecordDTO)
        linkStatsSaveProducer.send(producerMap)
    }

    private fun verificationWhitelist(originUrl: String?) {
        if (originUrl == null || !LinkUtil.isPublicHttpUrl(originUrl) || originUrl.length > 1024) {
            throw ClientException("跳转链接填写错误")
        }

        val enable = gotoDomainWhiteListConfiguration.enable
        if (enable == null || !enable) {
            return
        }

        val domain = LinkUtil.extractDomain(originUrl)
        if (domain == null || StrUtil.isBlank(domain)) {
            throw ClientException("跳转链接填写错误")
        }

        val details = gotoDomainWhiteListConfiguration.details
        if (details == null || !details.contains(domain)) {
            throw ClientException("演示环境为避免恶意攻击，请生成以下网站跳转链接：" + gotoDomainWhiteListConfiguration.names)
        }
    }

    private fun normalizeFullShortUrl(fullShortUrl: String?): String {
        if (fullShortUrl == null || StrUtil.isBlank(fullShortUrl)) {
            throw ClientException("短链接不能为空")
        }
        if (StrUtil.startWithIgnoreCase(fullShortUrl, "http://")) {
            return fullShortUrl.substring(7)
        }
        if (StrUtil.startWithIgnoreCase(fullShortUrl, "https://")) {
            return fullShortUrl.substring(8)
        }
        return fullShortUrl
    }

    @Throws(IOException::class)
    private fun doRedirect(
        targetUrl: String, fullShortUrl: String, request: ServletRequest, response: ServletResponse
    ) {
        try {
            linkStats(buildLinkStatsRecordAndSetUser(fullShortUrl, request, response))
        } catch (ex: Exception) {
            logger.warn("Enqueue redirect statistics failed, fullShortUrl={}, reason={}", fullShortUrl, ex.message)
        }
        (response as HttpServletResponse).sendRedirect(targetUrl)
    }

    @Throws(IOException::class)
    private fun doNotFound(response: ServletResponse) {
        (response as HttpServletResponse).sendRedirect("/page/notfound")
    }

    private companion object {
        private val logger: Logger = LoggerFactory.getLogger(LinkServiceImpl::class.java)
        const val MAX_BATCH_CREATE_SIZE = 100
    }
}
