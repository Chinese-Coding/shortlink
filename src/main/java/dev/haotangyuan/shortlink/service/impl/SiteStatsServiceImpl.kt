package dev.haotangyuan.shortlink.service.impl

import com.baomidou.mybatisplus.core.metadata.IPage
import com.baomidou.mybatisplus.extension.kotlin.KtQueryWrapper
import dev.haotangyuan.shortlink.common.constant.UserConstant.Companion.PUBLIC_GID
import dev.haotangyuan.shortlink.common.constant.UserConstant.Companion.PUBLIC_USERNAME
import dev.haotangyuan.shortlink.common.convention.exception.ClientException
import dev.haotangyuan.shortlink.dao.entity.GroupDO
import dev.haotangyuan.shortlink.dao.entity.LinkGotoDO
import dev.haotangyuan.shortlink.dao.entity.UserDO
import dev.haotangyuan.shortlink.dao.mapper.GroupMapper
import dev.haotangyuan.shortlink.dao.mapper.LinkGotoMapper
import dev.haotangyuan.shortlink.dao.mapper.SiteStatsMapper
import dev.haotangyuan.shortlink.dao.mapper.UserMapper
import dev.haotangyuan.shortlink.dto.req.GroupStatsAccessRecordReqDTO
import dev.haotangyuan.shortlink.dto.req.GroupStatsReqDTO
import dev.haotangyuan.shortlink.dto.req.LinkStatsAccessRecordReqDTO
import dev.haotangyuan.shortlink.dto.req.LinkStatsReqDTO
import dev.haotangyuan.shortlink.service.LinkStatsService
import dev.haotangyuan.shortlink.service.SiteStatsService
import dev.haotangyuan.shortlink.vo.LinkStatsAccessDailyVO
import dev.haotangyuan.shortlink.vo.LinkStatsAccessRecordVO
import dev.haotangyuan.shortlink.vo.LinkStatsBrowserVO
import dev.haotangyuan.shortlink.vo.LinkStatsDeviceVO
import dev.haotangyuan.shortlink.vo.LinkStatsLocaleCNVO
import dev.haotangyuan.shortlink.vo.LinkStatsNetworkVO
import dev.haotangyuan.shortlink.vo.LinkStatsOsVO
import dev.haotangyuan.shortlink.vo.LinkStatsVO
import dev.haotangyuan.shortlink.vo.SiteStatsVO
import dev.haotangyuan.shortlink.vo.SiteTopLinkVO
import org.springframework.stereotype.Service
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/**
 * 超管统计实现层
 *
 * @author haotangyuan
 */
@Service
class SiteStatsServiceImpl(
    private val siteStatsMapper: SiteStatsMapper,
    private val linkStatsService: LinkStatsService,
    private val linkGotoMapper: LinkGotoMapper,
    private val groupMapper: GroupMapper,
    private val userMapper: UserMapper,
) : SiteStatsService {

    override fun siteStats(startDate: String?, endDate: String?): SiteStatsVO {
        val (start, end) = parseRange(startDate, endDate)
        val from = "$start 00:00:00"
        val to = "$end 23:59:59"
        val totals = siteStatsMapper.totals(from, to).orEmpty()
        val dailyByDate = siteStatsMapper.daily(from, to).associateBy { it["date"].toString().take(10) }
        val hourly = siteStatsMapper.hourly(from, to).associate { toInt(it["key"]) to toInt(it["cnt"]) }
        return SiteStatsVO(
            pv = toInt(totals["pv"]),
            uv = toInt(totals["uv"]),
            uip = toInt(totals["uip"]),
            activeLinks = toInt(totals["activeLinks"]),
            userCount = userMapper.selectCount(KtQueryWrapper(UserDO::class.java).eq(UserDO::delFlag, 0)),
            daily = generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(end) }.map { day ->
                val row = dailyByDate[day.toString()]
                LinkStatsAccessDailyVO(
                    date = day.toString(),
                    pv = toInt(row?.get("pv")),
                    uv = toInt(row?.get("uv")),
                    uip = toInt(row?.get("uip")),
                )
            }.toList(),
            hourStats = (0 until 24).map { hourly[it] ?: 0 },
            topLinks = topLinks(from, to),
            browserStats = ratios(siteStatsMapper.browsers(from, to)) { k, c, r -> LinkStatsBrowserVO(c, k, r) },
            osStats = ratios(siteStatsMapper.oses(from, to)) { k, c, r -> LinkStatsOsVO(c, k, r) },
            deviceStats = ratios(siteStatsMapper.devices(from, to)) { k, c, r -> LinkStatsDeviceVO(c, k, r) },
            networkStats = ratios(siteStatsMapper.networks(from, to)) { k, c, r -> LinkStatsNetworkVO(c, k, r) },
            localeCnStats = ratios(siteStatsMapper.locales(from, to)) { k, c, r -> LinkStatsLocaleCNVO(c, k, r) },
        )
    }

    override fun groupStats(req: GroupStatsReqDTO): LinkStatsVO =
        linkStatsService.groupStatsWithoutOwnershipCheck(req)

    override fun groupAccessRecords(req: GroupStatsAccessRecordReqDTO): IPage<LinkStatsAccessRecordVO> =
        linkStatsService.groupAccessRecordWithoutOwnershipCheck(req)

    override fun linkStats(req: LinkStatsReqDTO): LinkStatsVO {
        val fullShortUrl = normalizeFullShortUrl(req.fullShortUrl)
        req.fullShortUrl = fullShortUrl
        req.gid = findGid(fullShortUrl)
        return linkStatsService.linkStatsWithoutOwnershipCheck(req)
    }

    override fun linkAccessRecords(req: LinkStatsAccessRecordReqDTO): IPage<LinkStatsAccessRecordVO> {
        val fullShortUrl = normalizeFullShortUrl(req.fullShortUrl)
        req.fullShortUrl = fullShortUrl
        req.gid = findGid(fullShortUrl)
        return linkStatsService.linkAccessRecordWithoutOwnershipCheck(req)
    }

    /**
     * 热门链接补上所属用户。
     * - t_link_goto 按完整短链分片，逐条查（最多 10 条），每条只落一个分片；
     * - t_group 按 username 分片，按 gid 批量查会广播到 16 张分表。只有超管页面调用、最多 10 个 gid，可以接受。
     */
    private fun topLinks(from: String, to: String): List<SiteTopLinkVO> {
        val rows = siteStatsMapper.topLinks(from, to, TOP_LINK_LIMIT)
        val gidByUrl = rows.associate { row ->
            val url = row["fullShortUrl"].toString()
            url to linkGotoMapper.selectOne(
                KtQueryWrapper(LinkGotoDO::class.java).eq(LinkGotoDO::fullShortUrl, url)
            )?.gid
        }
        val ownerGids = gidByUrl.values.filterNotNull().filter { it != PUBLIC_GID }.distinct()
        val usernameByGid = if (ownerGids.isEmpty()) emptyMap() else groupMapper.selectList(
            KtQueryWrapper(GroupDO::class.java).`in`(GroupDO::gid, ownerGids).eq(GroupDO::delFlag, 0)
        ).associate { it.gid to it.username }
        return rows.map { row ->
            val url = row["fullShortUrl"].toString()
            val gid = gidByUrl[url]
            SiteTopLinkVO(
                fullShortUrl = url,
                pv = toInt(row["pv"]),
                uv = toInt(row["uv"]),
                gid = gid,
                username = if (gid == PUBLIC_GID) PUBLIC_USERNAME else usernameByGid[gid],
            )
        }
    }

    /** 前端展示的链接可能带协议，路由表和统计表里存的都是不带协议的 */
    private fun normalizeFullShortUrl(fullShortUrl: String?): String {
        if (fullShortUrl.isNullOrBlank()) throw ClientException("短链接不能为空")
        return fullShortUrl.trim().removePrefix("http://").removePrefix("https://")
    }

    private fun findGid(fullShortUrl: String): String =
        linkGotoMapper.selectOne(
            KtQueryWrapper(LinkGotoDO::class.java).eq(LinkGotoDO::fullShortUrl, fullShortUrl)
        )?.gid ?: throw ClientException("短链接不存在")

    private fun parseRange(startDate: String?, endDate: String?): Pair<LocalDate, LocalDate> {
        if (startDate.isNullOrBlank() || endDate.isNullOrBlank()) throw ClientException("统计日期不能为空")
        val (start, end) = try {
            LocalDate.parse(startDate.trim().take(10)) to LocalDate.parse(endDate.trim().take(10))
        } catch (_: DateTimeParseException) {
            throw ClientException("统计日期格式不正确")
        }
        if (start.isAfter(end)) throw ClientException("开始日期不能晚于结束日期")
        // 与分组、单链接统计保持一致，单次最多 366 天
        if (ChronoUnit.DAYS.between(start, end) > 366) throw ClientException("单次最多查询 366 天统计数据")
        return start to end
    }

    private fun <T> ratios(rows: List<Map<String, Any?>>, build: (String?, Int, Double) -> T): List<T> {
        val sum = rows.sumOf { toInt(it["cnt"]) }
        return rows.map { row ->
            val cnt = toInt(row["cnt"])
            val ratio = if (sum == 0) 0.0 else (cnt.toDouble() / sum * 100.0).roundToInt() / 100.0
            build(row["key"]?.toString(), cnt, ratio)
        }
    }

    private fun toInt(value: Any?): Int = (value as? Number)?.toInt() ?: 0

    private companion object {
        const val TOP_LINK_LIMIT = 10
    }
}
