package dev.haotangyuan.shortlink.service.impl

import com.baomidou.mybatisplus.core.metadata.IPage
import com.baomidou.mybatisplus.extension.plugins.pagination.Page
import dev.haotangyuan.shortlink.common.biz.user.GroupOwnershipVerifier
import dev.haotangyuan.shortlink.common.convention.exception.ClientException
import dev.haotangyuan.shortlink.dao.entity.LinkAccessLogsDO
import dev.haotangyuan.shortlink.dao.entity.LinkAccessStatsDO
import dev.haotangyuan.shortlink.dao.mapper.LinkAccessLogsMapper
import dev.haotangyuan.shortlink.dao.mapper.LinkAccessStatsMapper
import dev.haotangyuan.shortlink.dao.mapper.LinkBrowserStatsMapper
import dev.haotangyuan.shortlink.dao.mapper.LinkDeviceStatsMapper
import dev.haotangyuan.shortlink.dao.mapper.LinkLocaleStatsMapper
import dev.haotangyuan.shortlink.dao.mapper.LinkNetworkStatsMapper
import dev.haotangyuan.shortlink.dao.mapper.LinkOsStatsMapper
import dev.haotangyuan.shortlink.dto.req.GroupStatsReqDTO
import dev.haotangyuan.shortlink.dto.req.LinkStatsAccessRecordReqDTO
import dev.haotangyuan.shortlink.vo.LinkStatsAccessRecordVO
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.ArgumentMatchers
import org.mockito.Mock
import org.mockito.Mockito.`when`
import org.mockito.junit.jupiter.MockitoExtension
import java.util.Date

/**
 * Mockito 的 any() 在 Kotlin 中返回 null，直接传给非空参数会失败；
 * 这里先注册匹配器，再返回一个仅用于通过类型检查的 null。
 */
private fun <T> anyNonNull(): T {
    ArgumentMatchers.any<T>()
    @Suppress("UNCHECKED_CAST")
    return null as T
}

@ExtendWith(MockitoExtension::class)
class LinkStatsServiceImplTest {

    @Mock
    private lateinit var ownershipVerifier: GroupOwnershipVerifier

    @Mock
    private lateinit var accessStatsMapper: LinkAccessStatsMapper

    @Mock
    private lateinit var localeStatsMapper: LinkLocaleStatsMapper

    @Mock
    private lateinit var accessLogsMapper: LinkAccessLogsMapper

    @Mock
    private lateinit var browserStatsMapper: LinkBrowserStatsMapper

    @Mock
    private lateinit var osStatsMapper: LinkOsStatsMapper

    @Mock
    private lateinit var deviceStatsMapper: LinkDeviceStatsMapper

    @Mock
    private lateinit var networkStatsMapper: LinkNetworkStatsMapper

    private lateinit var service: LinkStatsServiceImpl

    @BeforeEach
    fun setUp() {
        service = LinkStatsServiceImpl(
            ownershipVerifier,
            accessStatsMapper,
            localeStatsMapper,
            accessLogsMapper,
            browserStatsMapper,
            osStatsMapper,
            deviceStatsMapper,
            networkStatsMapper
        )
    }

    @Test
    fun groupTotalsUseDistinctVisitorsAcrossTheWholeRange() {
        val firstDay = LinkAccessStatsDO(
            date = Date(1767225600000L),
            pv = 1,
            uv = 1,
            uip = 1,
        )
        val secondDay = LinkAccessStatsDO(
            date = Date(1767312000000L),
            pv = 1,
            uv = 1,
            uip = 1,
        )
        `when`(accessStatsMapper.listStatsByGroup(anyNonNull())).thenReturn(listOf(firstDay, secondDay))
        `when`(accessLogsMapper.findPvUvUidStatsByGroup(anyNonNull())).thenReturn(
            LinkAccessStatsDO(
                pv = 2,
                uv = 1,
                uip = 1,
            )
        )
        `when`(accessStatsMapper.listHourStatsByGroup(anyNonNull())).thenReturn(emptyList())
        `when`(accessStatsMapper.listWeekdayStatsByGroup(anyNonNull())).thenReturn(emptyList())
        `when`(localeStatsMapper.listLocaleByGroup(anyNonNull())).thenReturn(emptyList())
        `when`(accessLogsMapper.listTopIpByGroup(anyNonNull())).thenReturn(emptyList())
        `when`(browserStatsMapper.listBrowserStatsByGroup(anyNonNull())).thenReturn(emptyList())
        `when`(osStatsMapper.listOsStatsByGroup(anyNonNull())).thenReturn(emptyList())
        `when`(deviceStatsMapper.listDeviceStatsByGroup(anyNonNull())).thenReturn(emptyList())
        `when`(networkStatsMapper.listNetworkStatsByGroup(anyNonNull())).thenReturn(emptyList())
        val request = GroupStatsReqDTO()
        request.gid = "group-1"
        request.startDate = "2026-01-01"
        request.endDate = "2026-01-02"

        val result = service.groupShortLinkStats(request)

        assertEquals(2, result.pv)
        assertEquals(1, result.uv)
        assertEquals(1, result.uip)
    }

    @Test
    fun emptyAccessRecordPagePreservesTheTotalAndUsesOwnershipAwareQuery() {
        val sourcePage = Page<LinkAccessLogsDO>(2, 10)
        sourcePage.setTotal(25)
        `when`(accessLogsMapper.selectLinkPage(anyNonNull(), anyNonNull())).thenReturn(sourcePage)
        val request = LinkStatsAccessRecordReqDTO()
        request.gid = "group-1"
        request.fullShortUrl = "short.example/abc123"
        request.startDate = "2026-01-01"
        request.endDate = "2026-01-02"
        request.current = 2

        val result: IPage<LinkStatsAccessRecordVO> = service.shortLinkStatsAccessRecord(request)

        assertEquals(25L, result.total)
        assertEquals(0, request.enableStatus)
    }

    @Test
    fun statsRangeIsBounded() {
        val request = GroupStatsReqDTO()
        request.gid = "group-1"
        request.startDate = "2024-01-01"
        request.endDate = "2026-01-02"

        assertThrows(ClientException::class.java) { service.groupShortLinkStats(request) }
    }
}
