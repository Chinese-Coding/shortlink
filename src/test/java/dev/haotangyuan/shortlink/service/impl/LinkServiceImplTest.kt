package dev.haotangyuan.shortlink.service.impl

import com.baomidou.mybatisplus.core.conditions.Wrapper
import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import dev.haotangyuan.shortlink.common.bloom.RedisBloomFilter
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.BANNED_GID_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.GOTO_SHORT_LINK_KEY
import org.junit.jupiter.api.Assertions.assertTrue
import java.util.concurrent.TimeUnit
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.junit.jupiter.api.Assertions.assertNull
import org.springframework.data.redis.core.SetOperations
import org.springframework.data.redis.core.ValueOperations
import org.springframework.data.redis.core.types.Expiration
import dev.haotangyuan.shortlink.common.biz.user.GroupOwnershipVerifier
import dev.haotangyuan.shortlink.common.config.GotoDomainWhiteListConfiguration
import dev.haotangyuan.shortlink.common.config.RedirectCacheEntry
import dev.haotangyuan.shortlink.common.convention.exception.ClientException
import dev.haotangyuan.shortlink.dao.entity.LinkDO
import dev.haotangyuan.shortlink.dao.entity.LinkGotoDO
import dev.haotangyuan.shortlink.dao.mapper.LinkAccessStatsMapper
import dev.haotangyuan.shortlink.dao.mapper.LinkGotoMapper
import dev.haotangyuan.shortlink.dao.mapper.LinkMapper
import dev.haotangyuan.shortlink.dto.req.LinkBatchCreateReqDTO
import dev.haotangyuan.shortlink.dto.req.LinkUpdateReqDTO
import dev.haotangyuan.shortlink.mq.consumer.LinkStatsSaver
import dev.haotangyuan.shortlink.mq.producer.LinkStatsSaveProducer
import dev.haotangyuan.shortlink.toolkit.LinkUtil
import dev.haotangyuan.shortlink.vo.LinkCreateVO
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import dev.haotangyuan.shortlink.testsupport.MybatisPlusTestSupport
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.redisson.api.RLock
import org.redisson.api.RReadWriteLock
import org.redisson.api.RedissonClient
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.transaction.support.TransactionCallback
import org.springframework.transaction.support.TransactionTemplate
import java.util.Collections
import java.util.Date
import java.util.concurrent.locks.ReentrantLock

/**
 * Mockito 的 any() 在 Kotlin 中返回 null，直接传给非空参数会失败；
 * 这里先注册匹配器，再返回一个仅用于通过类型检查的 null。
 */
private fun <T> anyNonNull(): T {
    ArgumentMatchers.any<T>()
    @Suppress("UNCHECKED_CAST")
    return null as T
}

class LinkServiceImplTest {

    init {
        MybatisPlusTestSupport.initTableInfo()
    }

    @Suppress("UNCHECKED_CAST")
    private fun newService(
        linkGotoMapper: LinkGotoMapper = mock(LinkGotoMapper::class.java),
        bloomFilter: RedisBloomFilter = mock(RedisBloomFilter::class.java),
        stringRedisTemplate: StringRedisTemplate = mock(StringRedisTemplate::class.java),
        redirectLockCache: Cache<String, ReentrantLock> = mock(Cache::class.java) as Cache<String, ReentrantLock>,
        redirectCache: Cache<String, RedirectCacheEntry> = mock(Cache::class.java) as Cache<String, RedirectCacheEntry>,
        redissonClient: RedissonClient = mock(RedissonClient::class.java),
        whiteList: GotoDomainWhiteListConfiguration = mock(GotoDomainWhiteListConfiguration::class.java),
        linkStatsSaver: LinkStatsSaver = mock(LinkStatsSaver::class.java),
        transactionTemplate: TransactionTemplate = mock(TransactionTemplate::class.java),
    ): LinkServiceImpl = LinkServiceImpl(
        bloomFilter,
        linkGotoMapper,
        stringRedisTemplate,
        redissonClient,
        mock(LinkAccessStatsMapper::class.java),
        mock(LinkTodayStatsQuery::class.java),
        whiteList,
        mock(LinkStatsSaveProducer::class.java),
        linkStatsSaver,
        mock(GroupOwnershipVerifier::class.java),
        mock(LinkUtil::class.java),
        redirectLockCache,
        redirectCache,
        transactionTemplate
    )

    @Test
    fun updateAcceptsFullShortUrlReturnedByCreate() {
        val linkMapper = mock(LinkMapper::class.java)
        val whiteList = mock(GotoDomainWhiteListConfiguration::class.java)
        `when`(whiteList.enable).thenReturn(false)
        val service = newService(whiteList = whiteList)
        ReflectionTestUtils.setField(service, "baseMapper", linkMapper)
        `when`(linkMapper.selectOne(anyNonNull<Wrapper<LinkDO>>())).thenThrow(IllegalStateException("stop after lookup"))
        val request = LinkUpdateReqDTO()
        request.originGid = "group-1"
        request.gid = "group-1"
        request.fullShortUrl = "http://127.0.0.1:8068/abc123"
        request.originUrl = "https://github.com/openai"
        request.validDateType = 0

        assertThrows(IllegalStateException::class.java) { service.updateLink(request) }

        assertEquals("127.0.0.1:8068/abc123", request.fullShortUrl)
    }

    @Test
    fun movingLinkUpdatesTheRouteInPlace() {
        val linkMapper = mock(LinkMapper::class.java)
        val linkGotoMapper = mock(LinkGotoMapper::class.java)
        val redissonClient = mock(RedissonClient::class.java)
        val readWriteLock = mock(RReadWriteLock::class.java)
        val writeLock = mock(RLock::class.java)
        `when`(redissonClient.getReadWriteLock(ArgumentMatchers.anyString())).thenReturn(readWriteLock)
        `when`(readWriteLock.writeLock()).thenReturn(writeLock)
        val whiteList = mock(GotoDomainWhiteListConfiguration::class.java)
        `when`(whiteList.enable).thenReturn(false)
        val linkStatsSaver = mock(LinkStatsSaver::class.java)
        val service = newService(
            linkGotoMapper = linkGotoMapper,
            redissonClient = redissonClient,
            whiteList = whiteList,
            linkStatsSaver = linkStatsSaver,
        )
        ReflectionTestUtils.setField(service, "baseMapper", linkMapper)
        val validDate = Date(System.currentTimeMillis() + 86_400_000L)
        val existing = LinkDO(
            domain = "short.example",
            shortUri = "abc123",
            fullShortUrl = "short.example/abc123",
            originUrl = "https://github.com/openai",
            gid = "group-1",
            createdType = 0,
            validDateType = 1,
            validDate = validDate,
            enableStatus = 0,
            totalPv = 1,
            totalUv = 1,
            totalUip = 1,
        )
        val createTime = Date(System.currentTimeMillis() - 86_400_000L)
        existing.createTime = createTime
        `when`(linkMapper.selectOne(anyNonNull<Wrapper<LinkDO>>())).thenReturn(existing)
        `when`(linkMapper.update(anyNonNull<LinkDO>(), anyNonNull<Wrapper<LinkDO>>())).thenReturn(1)
        `when`(linkMapper.insert(anyNonNull<LinkDO>())).thenReturn(1)
        `when`(linkGotoMapper.update(anyNonNull<LinkGotoDO>(), anyNonNull<Wrapper<LinkGotoDO>>())).thenReturn(1)
        val request = LinkUpdateReqDTO()
        request.originGid = "group-1"
        request.gid = "group-2"
        request.fullShortUrl = "short.example/abc123"
        request.originUrl = existing.originUrl
        request.validDateType = 1
        request.validDate = validDate

        service.updateLink(request)

        verify(linkGotoMapper).update(anyNonNull<LinkGotoDO>(), anyNonNull<Wrapper<LinkGotoDO>>())
        verify(linkGotoMapper, never()).selectOne(anyNonNull<Wrapper<LinkGotoDO>>())
        verify(linkGotoMapper, never()).delete(anyNonNull<Wrapper<LinkGotoDO>>())
        verify(linkGotoMapper, never()).insert(anyNonNull<LinkGotoDO>())
        verify(linkStatsSaver).invalidateGidCache("short.example/abc123")
        val insertedLink = ArgumentCaptor.forClass(LinkDO::class.java)
        verify(linkMapper).insert(insertedLink.capture())
        assertEquals("short.example", insertedLink.value.domain)
        assertEquals(createTime, insertedLink.value.createTime)
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun restoreUrlRefusesLinksOfBannedOwnersWithoutCachingAnything() {
        val bloomFilter = mock(RedisBloomFilter::class.java)
        val redis = mock(StringRedisTemplate::class.java)
        val valueOps = mock(ValueOperations::class.java) as ValueOperations<String, String>
        val setOps = mock(SetOperations::class.java) as SetOperations<String, String>
        `when`(redis.opsForValue()).thenReturn(valueOps)
        `when`(redis.opsForSet()).thenReturn(setOps)
        val linkGotoMapper = mock(LinkGotoMapper::class.java)
        val linkMapper = mock(LinkMapper::class.java)
        val redirectCache = Caffeine.newBuilder().build<String, RedirectCacheEntry>()
        val service = newService(
            linkGotoMapper = linkGotoMapper,
            bloomFilter = bloomFilter,
            stringRedisTemplate = redis,
            redirectLockCache = Caffeine.newBuilder().build(),
            redirectCache = redirectCache,
        )
        ReflectionTestUtils.setField(service, "baseMapper", linkMapper)
        val fullShortUrl = "short.example/abc123"
        `when`(bloomFilter.contains(fullShortUrl)).thenReturn(true)
        `when`(linkGotoMapper.selectOne(anyNonNull<Wrapper<LinkGotoDO>>()))
            .thenReturn(LinkGotoDO(gid = "g1", fullShortUrl = fullShortUrl))
        `when`(setOps.isMember(BANNED_GID_KEY, "g1")).thenReturn(true)
        val request = mock(HttpServletRequest::class.java)
        `when`(request.serverName).thenReturn("short.example")
        `when`(request.serverPort).thenReturn(80)
        val response = mock(HttpServletResponse::class.java)

        service.restoreUrl("abc123", request, response)

        verify(response).sendRedirect("/page/notfound")
        verify(linkMapper, never()).selectOne(anyNonNull<Wrapper<LinkDO>>())
        // 不写跳转缓存，也不写空值缓存，解封后无需清理
        verify(valueOps, never()).set(anyNonNull(), anyNonNull(), anyNonNull<Expiration>())
        assertNull(redirectCache.getIfPresent(fullShortUrl))
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun redisHitCachesLocallyOnlyUntilTheRedisKeyExpires() {
        val redis = mock(StringRedisTemplate::class.java)
        val valueOps = mock(ValueOperations::class.java) as ValueOperations<String, String>
        `when`(redis.opsForValue()).thenReturn(valueOps)
        val redirectCache = Caffeine.newBuilder().build<String, RedirectCacheEntry>()
        val service = newService(stringRedisTemplate = redis, redirectCache = redirectCache)
        val fullShortUrl = "short.example/abc123"
        val key = GOTO_SHORT_LINK_KEY.format(fullShortUrl)
        `when`(valueOps.get(key)).thenReturn("https://example.com")
        `when`(redis.getExpire(key, TimeUnit.MILLISECONDS)).thenReturn(10_000L)
        val request = mock(HttpServletRequest::class.java)
        `when`(request.serverName).thenReturn("short.example")
        `when`(request.serverPort).thenReturn(80)
        val response = mock(HttpServletResponse::class.java)
        val before = System.currentTimeMillis()

        service.restoreUrl("abc123", request, response)

        verify(response).sendRedirect("https://example.com")
        val entry = redirectCache.getIfPresent(fullShortUrl)
        assertEquals("https://example.com", entry?.originUrl)
        assertTrue(entry!!.expireAtMillis in (before + 10_000L)..(System.currentTimeMillis() + 10_000L))
    }

    @Test
    fun batchCreateRejectsOversizedRequests() {
        val service = newService()
        val request = LinkBatchCreateReqDTO()
        request.originUrls = Collections.nCopies(101, "https://example.com")

        assertThrows(ClientException::class.java) { service.batchCreateLink(request) }
    }

    @Test
    fun batchCreateRunsEachItemInTransaction() {
        val transactionTemplate = mock(TransactionTemplate::class.java)
        `when`(transactionTemplate.execute(anyNonNull<TransactionCallback<LinkCreateVO>>())).thenReturn(
            LinkCreateVO(
                fullShortUrl = "http://127.0.0.1:8068/abc123",
                originUrl = "https://example.com",
                gid = "group-1",
            )
        )
        val service = newService(transactionTemplate = transactionTemplate)
        val request = LinkBatchCreateReqDTO()
        request.gid = "group-1"
        request.originUrls = Collections.singletonList("https://example.com")

        val result = service.batchCreateLink(request)

        assertEquals(1, result.total)
        verify(transactionTemplate).execute(anyNonNull<TransactionCallback<LinkCreateVO>>())
    }
}
