package dev.haotangyuan.shortlink.service.impl

import com.github.benmanes.caffeine.cache.Caffeine
import dev.haotangyuan.shortlink.common.biz.user.GroupOwnershipVerifier
import dev.haotangyuan.shortlink.common.config.RedirectCacheEntry
import dev.haotangyuan.shortlink.dao.entity.LinkDO
import dev.haotangyuan.shortlink.dao.mapper.LinkMapper
import dev.haotangyuan.shortlink.dto.req.RecycleBinSaveReqDTO
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import dev.haotangyuan.shortlink.testsupport.MybatisPlusTestSupport
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.test.util.ReflectionTestUtils

class RecycleBinServiceImplTest {

    init {
        MybatisPlusTestSupport.initTableInfo()
    }

    @Test
    fun recordsTheTimeWhenALinkEntersTheRecycleBin() {
        val linkMapper = mock(LinkMapper::class.java)
        val ownershipVerifier = mock(GroupOwnershipVerifier::class.java)
        val service = RecycleBinServiceImpl(
            mock(StringRedisTemplate::class.java),
            ownershipVerifier,
            Caffeine.newBuilder().build(),
        )
        ReflectionTestUtils.setField(service, "baseMapper", linkMapper)
        `when`(linkMapper.update(any(), any())).thenReturn(1)
        val request = RecycleBinSaveReqDTO()
        request.gid = "group-1"
        request.fullShortUrl = "short.example/abc123"
        val before = System.currentTimeMillis()

        service.saveRecycledBin(request)

        val linkCaptor = ArgumentCaptor.forClass(LinkDO::class.java)
        verify(linkMapper).update(linkCaptor.capture(), any())
        val updatedLink = linkCaptor.value
        assertEquals(1, updatedLink.enableStatus)
        assertTrue(requireNotNull(updatedLink.delTime) >= before)
        verify(ownershipVerifier).assertOwnedByCurrentUser("group-1")
    }

    @Test
    fun evictsLocalRedirectCacheWhenALinkEntersTheRecycleBin() {
        val linkMapper = mock(LinkMapper::class.java)
        val redirectCache = Caffeine.newBuilder().build<String, RedirectCacheEntry>()
        val service = RecycleBinServiceImpl(
            mock(StringRedisTemplate::class.java),
            mock(GroupOwnershipVerifier::class.java),
            redirectCache,
        )
        ReflectionTestUtils.setField(service, "baseMapper", linkMapper)
        `when`(linkMapper.update(any(), any())).thenReturn(1)
        // 链接最近被访问过，本地缓存里还有跳转目标
        redirectCache.put("short.example/abc123", RedirectCacheEntry("https://example.com", Long.MAX_VALUE))
        val request = RecycleBinSaveReqDTO()
        request.gid = "group-1"
        request.fullShortUrl = "short.example/abc123"

        service.saveRecycledBin(request)

        assertNull(redirectCache.getIfPresent("short.example/abc123"))
    }
}
