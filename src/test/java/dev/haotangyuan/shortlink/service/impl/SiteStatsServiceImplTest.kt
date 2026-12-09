package dev.haotangyuan.shortlink.service.impl

import dev.haotangyuan.shortlink.common.convention.exception.ClientException
import dev.haotangyuan.shortlink.dao.entity.GroupDO
import dev.haotangyuan.shortlink.dao.entity.LinkGotoDO
import dev.haotangyuan.shortlink.dao.mapper.GroupMapper
import dev.haotangyuan.shortlink.dao.mapper.LinkGotoMapper
import dev.haotangyuan.shortlink.dao.mapper.SiteStatsMapper
import dev.haotangyuan.shortlink.dao.mapper.UserMapper
import dev.haotangyuan.shortlink.dto.req.LinkStatsReqDTO
import dev.haotangyuan.shortlink.service.LinkStatsService
import dev.haotangyuan.shortlink.testsupport.MybatisPlusTestSupport
import dev.haotangyuan.shortlink.vo.LinkStatsVO
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.mock
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import java.sql.Date

class SiteStatsServiceImplTest {

    /** Kotlin 非空参数不能直接接 Mockito 的 any()（返回 null），这里绕一下类型检查 */
    @Suppress("UNCHECKED_CAST")
    private fun <T> anyNonNull(): T {
        any<T>()
        return null as T
    }

    init {
        MybatisPlusTestSupport.initTableInfo()
    }

    private val siteStatsMapper = mock(SiteStatsMapper::class.java)
    private val linkStatsService = mock(LinkStatsService::class.java)
    private val linkGotoMapper = mock(LinkGotoMapper::class.java)
    private val groupMapper = mock(GroupMapper::class.java)
    private val userMapper = mock(UserMapper::class.java)
    private val service = SiteStatsServiceImpl(siteStatsMapper, linkStatsService, linkGotoMapper, groupMapper, userMapper)

    @Test
    fun siteStatsFillsMissingDaysAndHoursAndComputesRatios() {
        `when`(siteStatsMapper.totals(anyString(), anyString()))
            .thenReturn(mapOf("pv" to 10L, "uv" to 6L, "uip" to 5L, "activeLinks" to 2L))
        `when`(siteStatsMapper.daily(anyString(), anyString()))
            .thenReturn(listOf(mapOf("date" to Date.valueOf("2026-12-02"), "pv" to 10L, "uv" to 6L, "uip" to 5L)))
        `when`(siteStatsMapper.hourly(anyString(), anyString())).thenReturn(listOf(mapOf("key" to 20, "cnt" to 10L)))
        `when`(siteStatsMapper.browsers(anyString(), anyString()))
            .thenReturn(listOf(mapOf("key" to "Chrome", "cnt" to 3L), mapOf("key" to "Safari", "cnt" to 1L)))
        `when`(userMapper.selectCount(any())).thenReturn(7L)

        val vo = service.siteStats("2026-12-01", "2026-12-03 23:59:59")

        assertEquals(10, vo.pv)
        assertEquals(2, vo.activeLinks)
        assertEquals(7L, vo.userCount)
        assertEquals(listOf("2026-12-01", "2026-12-02", "2026-12-03"), vo.daily.map { it.date })
        assertEquals(listOf(0, 10, 0), vo.daily.map { it.pv })
        assertEquals(24, vo.hourStats.size)
        assertEquals(10, vo.hourStats[20])
        assertEquals(listOf(0.75, 0.25), vo.browserStats.map { it.ratio })
    }

    @Test
    fun topLinksResolveOwnerAndKeepPublicLinksAsPublic() {
        `when`(siteStatsMapper.topLinks(anyString(), anyString(), anyInt())).thenReturn(listOf(
            mapOf("fullShortUrl" to "s/a", "pv" to 5L, "uv" to 3L),
            mapOf("fullShortUrl" to "s/b", "pv" to 2L, "uv" to 2L),
        ))
        `when`(linkGotoMapper.selectOne(any()))
            .thenReturn(LinkGotoDO(gid = "g1", fullShortUrl = "s/a"))
            .thenReturn(LinkGotoDO(gid = "public", fullShortUrl = "s/b"))
        `when`(groupMapper.selectList(any())).thenReturn(listOf(GroupDO(gid = "g1", username = "alice")))

        val top = service.siteStats("2026-12-01", "2026-12-01").topLinks

        assertEquals(listOf("alice", "public"), top.map { it.username })
    }

    @Test
    fun rejectsInvalidRanges() {
        assertThrows(ClientException::class.java) { service.siteStats(null, "2026-12-01") }
        assertThrows(ClientException::class.java) { service.siteStats("2026-12-02", "2026-12-01") }
        assertThrows(ClientException::class.java) { service.siteStats("2025-01-01", "2026-12-01") }
        assertThrows(ClientException::class.java) { service.siteStats("abc", "2026-12-01") }
    }

    @Test
    fun linkStatsLooksUpGidInsteadOfTrustingTheRequest() {
        `when`(linkGotoMapper.selectOne(any())).thenReturn(LinkGotoDO(gid = "real-gid", fullShortUrl = "s/a"))
        `when`(linkStatsService.linkStatsWithoutOwnershipCheck(anyNonNull())).thenReturn(LinkStatsVO())
        val req = LinkStatsReqDTO().apply {
            fullShortUrl = "http://s/a"
            gid = "forged-gid"
        }

        service.linkStats(req)

        assertEquals("real-gid", req.gid)
        // 统计 SQL 按不带协议的短链接匹配
        assertEquals("s/a", req.fullShortUrl)
        verify(linkStatsService).linkStatsWithoutOwnershipCheck(req)
    }

    @Test
    fun linkStatsFailsForUnknownLink() {
        `when`(linkGotoMapper.selectOne(any())).thenReturn(null)

        assertThrows(ClientException::class.java) {
            service.linkStats(LinkStatsReqDTO().apply { fullShortUrl = "s/missing" })
        }
        verifyNoInteractions(linkStatsService)
    }
}
