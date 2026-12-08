package dev.haotangyuan.shortlink.service.impl

import cn.hutool.core.bean.BeanUtil
import cn.hutool.core.collection.CollUtil
import cn.hutool.core.date.DateField
import cn.hutool.core.date.DateUtil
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
import dev.haotangyuan.shortlink.dto.req.GroupStatsAccessRecordReqDTO
import dev.haotangyuan.shortlink.dto.req.GroupStatsReqDTO
import dev.haotangyuan.shortlink.dto.req.LinkStatsAccessRecordReqDTO
import dev.haotangyuan.shortlink.dto.req.LinkStatsReqDTO
import dev.haotangyuan.shortlink.service.LinkStatsService
import dev.haotangyuan.shortlink.vo.LinkStatsAccessDailyVO
import dev.haotangyuan.shortlink.vo.LinkStatsAccessRecordVO
import dev.haotangyuan.shortlink.vo.LinkStatsBrowserVO
import dev.haotangyuan.shortlink.vo.LinkStatsDeviceVO
import dev.haotangyuan.shortlink.vo.LinkStatsLocaleCNVO
import dev.haotangyuan.shortlink.vo.LinkStatsNetworkVO
import dev.haotangyuan.shortlink.vo.LinkStatsOsVO
import dev.haotangyuan.shortlink.vo.LinkStatsTopIpVO
import dev.haotangyuan.shortlink.vo.LinkStatsUvVO
import dev.haotangyuan.shortlink.vo.LinkStatsVO
import org.springframework.stereotype.Service
import java.util.Collections
import java.util.stream.Collectors
import kotlin.math.roundToInt

/**
 * 访问统计接口实现层
 *
 * @author: haotangyuan
 */
@Service
class LinkStatsServiceImpl(
    private val groupOwnershipService: GroupOwnershipVerifier,
    private val linkAccessStatsMapper: LinkAccessStatsMapper,
    private val linkLocaleStatsMapper: LinkLocaleStatsMapper,
    private val linkAccessLogsMapper: LinkAccessLogsMapper,
    private val linkBrowserStatsMapper: LinkBrowserStatsMapper,
    private val linkOsStatsMapper: LinkOsStatsMapper,
    private val linkDeviceStatsMapper: LinkDeviceStatsMapper,
    private val linkNetworkStatsMapper: LinkNetworkStatsMapper,
) : LinkStatsService {

    override fun oneShortLinkStats(linkStatsReqDTO: LinkStatsReqDTO): LinkStatsVO {
        groupOwnershipService.assertOwnedByCurrentUser(requireGid(linkStatsReqDTO.gid))
        return linkStatsWithoutOwnershipCheck(linkStatsReqDTO)
    }

    override fun linkStatsWithoutOwnershipCheck(linkStatsReqDTO: LinkStatsReqDTO): LinkStatsVO {
        requireGid(linkStatsReqDTO.gid)
        linkStatsReqDTO.endDate =
            normalizeAndValidateEndDate(linkStatsReqDTO.startDate, linkStatsReqDTO.endDate)
        if (linkStatsReqDTO.enableStatus == null) {
            linkStatsReqDTO.enableStatus = 0
        }
        val statsResult = linkAccessStatsMapper.listStatsByShortLink(linkStatsReqDTO)
        val listStatsByShortLink: List<LinkAccessStatsDO> =
            if (CollUtil.isEmpty(statsResult)) Collections.emptyList() else statsResult
        // 基础访问数据（从访问日志表汇总，不依赖 stats 聚合表）
        val pvUvUidStatsByShortLink =
            linkAccessLogsMapper.findPvUvUidStatsByShortLink(linkStatsReqDTO) ?: LinkAccessStatsDO()
        // 基础访问详情
        val daily = buildDailyStats(
            linkStatsReqDTO.startDate, linkStatsReqDTO.endDate, listStatsByShortLink
        )
        // 地区访问详情
        val localeCnStats = ArrayList<LinkStatsLocaleCNVO>()
        val listedLocaleByShortLink = linkLocaleStatsMapper.listLocaleByShortLink(linkStatsReqDTO)
        val localeCnSum = listedLocaleByShortLink.sumOf { it.cnt ?: 0 }
        listedLocaleByShortLink.forEach { each ->
            val actualRatio = calculateRatio(each.cnt ?: 0, localeCnSum)
            val localeCNRespDTO = LinkStatsLocaleCNVO(
                cnt = each.cnt, locale = each.province, ratio = actualRatio
            )
            localeCnStats.add(localeCNRespDTO)
        }
        // 小时访问详情
        val hourStats = ArrayList<Int>()
        val listHourStatsByShortLink = linkAccessStatsMapper.listHourStatsByShortLink(linkStatsReqDTO)
        for (h in 0 until 24) {
            val hourCnt = listHourStatsByShortLink.firstOrNull { each -> each.hour == h }?.pv ?: 0
            hourStats.add(hourCnt)
        }
        // 高频访问IP详情
        val topIpStats = ArrayList<LinkStatsTopIpVO>()
        val listTopIpByShortLink = linkAccessLogsMapper.listTopIpByShortLink(linkStatsReqDTO)
        listTopIpByShortLink.forEach { each ->
            val statsTopIpRespDTO = LinkStatsTopIpVO(
                ip = each["ip"]?.toString(), cnt = Integer.parseInt(each["count"].toString())
            )
            topIpStats.add(statsTopIpRespDTO)
        }
        // 一周访问详情
        val weekdayStats = ArrayList<Int>()
        val listWeekdayStatsByShortLink = linkAccessStatsMapper.listWeekdayStatsByShortLink(linkStatsReqDTO)
        for (wd in 1 until 8) {
            val weekdayCnt = listWeekdayStatsByShortLink.firstOrNull { each -> each.weekday == wd }?.pv ?: 0
            weekdayStats.add(weekdayCnt)
        }
        // 浏览器访问详情
        val browserStats = ArrayList<LinkStatsBrowserVO>()
        val listBrowserStatsByShortLink = linkBrowserStatsMapper.listBrowserStatsByShortLink(linkStatsReqDTO)
        val browserSum = listBrowserStatsByShortLink.sumOf { each -> Integer.parseInt(each["count"].toString()) }
        listBrowserStatsByShortLink.forEach { each ->
            val cnt = Integer.parseInt(each["count"].toString())
            val actualRatio = calculateRatio(cnt, browserSum)
            val browserRespDTO = LinkStatsBrowserVO(
                cnt = cnt, browser = each["browser"]?.toString(), ratio = actualRatio
            )
            browserStats.add(browserRespDTO)
        }
        // 操作系统访问详情
        val osStats = ArrayList<LinkStatsOsVO>()
        val listOsStatsByShortLink = linkOsStatsMapper.listOsStatsByShortLink(linkStatsReqDTO)
        val osSum = listOsStatsByShortLink.sumOf { each -> Integer.parseInt(each["count"].toString()) }
        listOsStatsByShortLink.forEach { each ->
            val cnt = Integer.parseInt(each["count"].toString())
            val actualRatio = calculateRatio(cnt, osSum)
            val osRespDTO = LinkStatsOsVO(
                cnt = cnt,
                os = each["os"]?.toString(),
                ratio = actualRatio,
            )
            osStats.add(osRespDTO)
        }
        // 访客访问类型详情
        val uvTypeStats = ArrayList<LinkStatsUvVO>()
        val findUvTypeByShortLink = linkAccessLogsMapper.findUvTypeCntByShortLink(linkStatsReqDTO)
        val oldUserCnt = Integer.parseInt(findUvTypeByShortLink?.get("oldUserCnt")?.toString() ?: "0")
        val newUserCnt = Integer.parseInt(findUvTypeByShortLink?.get("newUserCnt")?.toString() ?: "0")
        val uvSum = oldUserCnt + newUserCnt
        val actualOldRatio = calculateRatio(oldUserCnt, uvSum)
        val actualNewRatio = calculateRatio(newUserCnt, uvSum)
        val newUvRespDTO = LinkStatsUvVO(
            uvType = "newUser", cnt = newUserCnt, ratio = actualNewRatio
        )
        uvTypeStats.add(newUvRespDTO)
        val oldUvRespDTO = LinkStatsUvVO(
            uvType = "oldUser", cnt = oldUserCnt, ratio = actualOldRatio
        )
        uvTypeStats.add(oldUvRespDTO)
        // 访问设备类型详情
        val deviceStats = ArrayList<LinkStatsDeviceVO>()
        val listDeviceStatsByShortLink = linkDeviceStatsMapper.listDeviceStatsByShortLink(linkStatsReqDTO)
        val deviceSum = listDeviceStatsByShortLink.sumOf { it.cnt ?: 0 }
        listDeviceStatsByShortLink.forEach { each ->
            val actualRatio = calculateRatio(each.cnt ?: 0, deviceSum)
            val deviceRespDTO = LinkStatsDeviceVO(
                cnt = each.cnt, device = each.device, ratio = actualRatio
            )
            deviceStats.add(deviceRespDTO)
        }
        // 访问网络类型详情
        val networkStats = ArrayList<LinkStatsNetworkVO>()
        val listNetworkStatsByShortLink = linkNetworkStatsMapper.listNetworkStatsByShortLink(linkStatsReqDTO)
        val networkSum = listNetworkStatsByShortLink.sumOf { it.cnt ?: 0 }
        listNetworkStatsByShortLink.forEach { each ->
            val actualRatio = calculateRatio(each.cnt ?: 0, networkSum)
            val networkRespDTO = LinkStatsNetworkVO(
                cnt = each.cnt, network = each.network, ratio = actualRatio
            )
            networkStats.add(networkRespDTO)
        }
        return LinkStatsVO(
            pv = pvUvUidStatsByShortLink.pv ?: 0,
            uv = pvUvUidStatsByShortLink.uv ?: 0,
            uip = pvUvUidStatsByShortLink.uip ?: 0,
            daily = daily,
            localeCnStats = localeCnStats,
            hourStats = hourStats,
            topIpStats = topIpStats,
            weekdayStats = weekdayStats,
            browserStats = browserStats,
            osStats = osStats,
            uvTypeStats = uvTypeStats,
            deviceStats = deviceStats,
            networkStats = networkStats,
        )
    }

    override fun shortLinkStatsAccessRecord(
        linkStatsAccessRecordReqDTO: LinkStatsAccessRecordReqDTO,
    ): IPage<LinkStatsAccessRecordVO> {
        groupOwnershipService.assertOwnedByCurrentUser(requireGid(linkStatsAccessRecordReqDTO.gid))
        return linkAccessRecordWithoutOwnershipCheck(linkStatsAccessRecordReqDTO)
    }

    override fun linkAccessRecordWithoutOwnershipCheck(
        linkStatsAccessRecordReqDTO: LinkStatsAccessRecordReqDTO,
    ): IPage<LinkStatsAccessRecordVO> {
        requireGid(linkStatsAccessRecordReqDTO.gid)
        linkStatsAccessRecordReqDTO.endDate = normalizeAndValidateEndDate(
            linkStatsAccessRecordReqDTO.startDate, linkStatsAccessRecordReqDTO.endDate
        )
        if (linkStatsAccessRecordReqDTO.enableStatus == null) {
            linkStatsAccessRecordReqDTO.enableStatus = 0
        }
        val page = Page<LinkAccessLogsDO>(linkStatsAccessRecordReqDTO.current, linkStatsAccessRecordReqDTO.size)
        val linkAccessLogsDOIPage = linkAccessLogsMapper.selectLinkPage(page, linkStatsAccessRecordReqDTO)
        return linkAccessLogsDOIPage.convert { each ->
            val linkStatsAccessRecordRespDTO = BeanUtil.toBean(each, LinkStatsAccessRecordVO::class.java)
            linkStatsAccessRecordRespDTO.uvType = if (each.firstFlag == true) "新访客" else "老访客"
            linkStatsAccessRecordRespDTO
        }
    }

    override fun groupShortLinkStats(groupStatsReqDTO: GroupStatsReqDTO): LinkStatsVO {
        groupOwnershipService.assertOwnedByCurrentUser(requireGid(groupStatsReqDTO.gid))
        return groupStatsWithoutOwnershipCheck(groupStatsReqDTO)
    }

    override fun groupStatsWithoutOwnershipCheck(groupStatsReqDTO: GroupStatsReqDTO): LinkStatsVO {
        requireGid(groupStatsReqDTO.gid)
        groupStatsReqDTO.endDate = normalizeAndValidateEndDate(
            groupStatsReqDTO.startDate, groupStatsReqDTO.endDate
        )
        val listStatsByGroup: List<LinkAccessStatsDO> = linkAccessStatsMapper.listStatsByGroup(groupStatsReqDTO)

        val aggregateStats = linkAccessLogsMapper.findPvUvUidStatsByGroup(groupStatsReqDTO) ?: LinkAccessStatsDO()
        val totalPv = aggregateStats.pv ?: 0
        val totalUv = aggregateStats.uv ?: 0
        val totalUip = aggregateStats.uip ?: 0

        val daily = buildDailyStats(
            groupStatsReqDTO.startDate, groupStatsReqDTO.endDate, listStatsByGroup
        )
        // 地区访问详情（仅国内）
        val localeCnStats = ArrayList<LinkStatsLocaleCNVO>()
        val listedLocaleByGroup = linkLocaleStatsMapper.listLocaleByGroup(groupStatsReqDTO)
        val localeCnSum = listedLocaleByGroup.sumOf { it.cnt ?: 0 }
        listedLocaleByGroup.forEach { each ->
            val actualRatio = calculateRatio(each.cnt ?: 0, localeCnSum)
            val localeCNRespDTO = LinkStatsLocaleCNVO(
                cnt = each.cnt, locale = each.province, ratio = actualRatio
            )
            localeCnStats.add(localeCNRespDTO)
        }
        // 小时访问详情
        val hourStats = ArrayList<Int>()
        val listHourStatsByGroup: List<LinkAccessStatsDO> =
            if (CollUtil.isNotEmpty(listStatsByGroup)) linkAccessStatsMapper.listHourStatsByGroup(groupStatsReqDTO)
            else ArrayList()
        for (h in 0 until 24) {
            val hourCnt = listHourStatsByGroup.firstOrNull { each -> each.hour == h }?.pv ?: 0
            hourStats.add(hourCnt)
        }
        // 高频访问IP详情
        val topIpStats = ArrayList<LinkStatsTopIpVO>()
        val listTopIpByGroup = linkAccessLogsMapper.listTopIpByGroup(groupStatsReqDTO)
        listTopIpByGroup.forEach { each ->
            val statsTopIpRespDTO = LinkStatsTopIpVO(
                ip = each["ip"]?.toString(), cnt = Integer.parseInt(each["count"].toString())
            )
            topIpStats.add(statsTopIpRespDTO)
        }
        // 一周访问详情
        val weekdayStats = ArrayList<Int>()
        val listWeekdayStatsByGroup: List<LinkAccessStatsDO> =
            if (CollUtil.isNotEmpty(listStatsByGroup)) linkAccessStatsMapper.listWeekdayStatsByGroup(groupStatsReqDTO)
            else ArrayList()
        for (wd in 1 until 8) {
            val weekdayCnt = listWeekdayStatsByGroup.firstOrNull { each -> each.weekday == wd }?.pv ?: 0
            weekdayStats.add(weekdayCnt)
        }
        // 浏览器访问详情
        val browserStats = ArrayList<LinkStatsBrowserVO>()
        val listBrowserStatsByGroup = linkBrowserStatsMapper.listBrowserStatsByGroup(groupStatsReqDTO)
        val browserSum = listBrowserStatsByGroup.sumOf { each -> Integer.parseInt(each["count"].toString()) }
        listBrowserStatsByGroup.forEach { each ->
            val cnt = Integer.parseInt(each["count"].toString())
            val actualRatio = calculateRatio(cnt, browserSum)
            val browserRespDTO = LinkStatsBrowserVO(
                cnt = cnt, browser = each["browser"]?.toString(), ratio = actualRatio
            )
            browserStats.add(browserRespDTO)
        }
        // 操作系统访问详情
        val osStats = ArrayList<LinkStatsOsVO>()
        val listOsStatsByGroup = linkOsStatsMapper.listOsStatsByGroup(groupStatsReqDTO)
        val osSum = listOsStatsByGroup.sumOf { each -> Integer.parseInt(each["count"].toString()) }
        listOsStatsByGroup.forEach { each ->
            val cnt = Integer.parseInt(each["count"].toString())
            val actualRatio = calculateRatio(cnt, osSum)
            val osRespDTO = LinkStatsOsVO(
                cnt = cnt, os = each["os"]?.toString(), ratio = actualRatio
            )
            osStats.add(osRespDTO)
        }
        // 访问设备类型详情
        val deviceStats = ArrayList<LinkStatsDeviceVO>()
        val listDeviceStatsByGroup = linkDeviceStatsMapper.listDeviceStatsByGroup(groupStatsReqDTO)
        val deviceSum = listDeviceStatsByGroup.sumOf { it.cnt ?: 0 }
        listDeviceStatsByGroup.forEach { each ->
            val actualRatio = calculateRatio(each.cnt ?: 0, deviceSum)
            val deviceRespDTO = LinkStatsDeviceVO(
                cnt = each.cnt, device = each.device, ratio = actualRatio
            )
            deviceStats.add(deviceRespDTO)
        }
        // 访问网络类型详情
        val networkStats = ArrayList<LinkStatsNetworkVO>()
        val listNetworkStatsByGroup = linkNetworkStatsMapper.listNetworkStatsByGroup(groupStatsReqDTO)
        val networkSum = listNetworkStatsByGroup.sumOf { it.cnt ?: 0 }
        listNetworkStatsByGroup.forEach { each ->
            val actualRatio = calculateRatio(each.cnt ?: 0, networkSum)
            val networkRespDTO = LinkStatsNetworkVO(
                cnt = each.cnt, network = each.network, ratio = actualRatio
            )
            networkStats.add(networkRespDTO)
        }

        return LinkStatsVO(
            pv = totalPv,
            uv = totalUv,
            uip = totalUip,
            daily = daily,
            localeCnStats = localeCnStats,
            hourStats = hourStats,
            topIpStats = topIpStats,
            weekdayStats = weekdayStats,
            browserStats = browserStats,
            osStats = osStats,
            deviceStats = deviceStats,
            networkStats = networkStats,
        )
    }

    override fun groupShortLinkStatsAccessRecord(
        groupStatsAccessRecordReqDTO: GroupStatsAccessRecordReqDTO,
    ): IPage<LinkStatsAccessRecordVO> {
        groupOwnershipService.assertOwnedByCurrentUser(requireGid(groupStatsAccessRecordReqDTO.gid))
        return groupAccessRecordWithoutOwnershipCheck(groupStatsAccessRecordReqDTO)
    }

    override fun groupAccessRecordWithoutOwnershipCheck(
        groupStatsAccessRecordReqDTO: GroupStatsAccessRecordReqDTO,
    ): IPage<LinkStatsAccessRecordVO> {
        requireGid(groupStatsAccessRecordReqDTO.gid)
        groupStatsAccessRecordReqDTO.endDate = normalizeAndValidateEndDate(
            groupStatsAccessRecordReqDTO.startDate, groupStatsAccessRecordReqDTO.endDate
        )
        val page = Page<LinkAccessLogsDO>(groupStatsAccessRecordReqDTO.current, groupStatsAccessRecordReqDTO.size)
        val linkAccessLogsDOIPage = linkAccessLogsMapper.selectGroupPage(page, groupStatsAccessRecordReqDTO)
        return linkAccessLogsDOIPage.convert { each ->
            val linkStatsAccessRecordRespDTO = BeanUtil.toBean(each, LinkStatsAccessRecordVO::class.java)
            linkStatsAccessRecordRespDTO.uvType = if (each.firstFlag == true) "新访客" else "老访客"
            linkStatsAccessRecordRespDTO
        }
    }

    /** 分组标识缺失时按分组校验器的口径返回客户端错误。 */
    private fun requireGid(gid: String?): String = gid ?: throw ClientException("分组标识为空")

    private fun buildDailyStats(
        startDate: String?, endDate: String?, stats: List<LinkAccessStatsDO>
    ): MutableList<LinkStatsAccessDailyVO> {
        val statsByDate = stats.stream()
            .filter { each -> each.date != null }
            .collect(
                Collectors.toMap(
                    { each -> DateUtil.formatDate(each.date) },
                    { each -> each },
                    { first, _ -> first },
                ),
            )
        return DateUtil.rangeToList(
            parseDate(startDate),
            parseDate(endDate),
            DateField.DAY_OF_MONTH
        ).stream()
            .map { each -> DateUtil.formatDate(each) }
            .map { date ->
                val dailyStats = statsByDate[date]
                LinkStatsAccessDailyVO(
                    date = date,
                    pv = dailyStats?.pv ?: 0,
                    uv = dailyStats?.uv ?: 0,
                    uip = dailyStats?.uip ?: 0,
                )
            }
            .toList()
    }

    /**
     * 显式选择 hutool 的 parse(CharSequence)。
     * Kotlin 传入 String 时会优先匹配 parse(String, String...)，patterns 为空导致解析失败，
     * 而 Java 调用会选 parse(CharSequence)。
     */
    private fun parseDate(date: String?) = DateUtil.parse(date as CharSequence?)

    private fun normalizeAndValidateEndDate(startDate: String?, endDate: String?): String {
        if (startDate == null || isJavaBlank(startDate) || endDate == null || isJavaBlank(endDate)) {
            throw ClientException("统计日期不能为空")
        }
        val normalizedEndDate = if (endDate.contains(" ")) endDate else "$endDate 23:59:59"
        try {
            val start = parseDate(startDate)
            val end = parseDate(normalizedEndDate)
            if (start.after(end)) {
                throw ClientException("开始日期不能晚于结束日期")
            }
            if (DateUtil.betweenDay(start, end, true) > 366) {
                throw ClientException("单次最多查询 366 天统计数据")
            }
            return normalizedEndDate
        } catch (ex: ClientException) {
            throw ex
        } catch (ex: Exception) {
            throw ClientException("统计日期格式不正确")
        }
    }

    /** 与 Java String.isBlank 保持一致的空白判断（Kotlin isBlank 额外把不换行空格视为空白）。 */
    private fun isJavaBlank(text: String): Boolean = text.codePoints().allMatch { Character.isWhitespace(it) }

    private fun calculateRatio(cnt: Int, sum: Int): Double {
        if (sum == 0) {
            return 0.0
        }
        return (cnt.toDouble() / sum * 100.0).roundToInt() / 100.0
    }
}
