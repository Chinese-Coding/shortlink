package dev.haotangyuan.shortlink.ai.tool

import com.alibaba.fastjson2.JSON
import dev.haotangyuan.shortlink.common.biz.user.UserContext
import dev.haotangyuan.shortlink.dto.req.GroupStatsReqDTO
import dev.haotangyuan.shortlink.dto.req.LinkPageReqDTO
import dev.haotangyuan.shortlink.dto.req.LinkStatsReqDTO
import dev.haotangyuan.shortlink.service.GroupService
import dev.haotangyuan.shortlink.service.LinkService
import dev.haotangyuan.shortlink.service.LinkStatsService
import io.agentscope.core.agent.RuntimeContext
import io.agentscope.core.tool.Tool
import io.agentscope.core.tool.ToolParam
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

/**
 * AI 统计查询工具
 * <p>
 * 供 ReActAgent 通过 @Tool 注解调用，查询短链接统计数据。
 * 所有方法返回 JSON 字符串，便于 Agent 解析并生成自然语言分析报告。
 *
 * @author: haotangyuan
 */
@Component
class StatsTools(
    private val linkStatsService: LinkStatsService,
    private val linkService: LinkService,
    private val groupService: GroupService,
) {

    /**
     * 查询单条短链的多维统计数据
     */
    @Tool(
        name = "get_link_stats",
        description = "查询单条短链接在指定日期范围内的多维度统计数据，包括 PV/UV/UIP、每日趋势、" +
            "小时分布、地区分布、浏览器分布、操作系统分布、设备类型、网络类型、" +
            "新老访客比例、高频访问 IP 等。当用户询问某条短链的数据表现时使用此工具。"
    )
    fun getLinkStats(
        @ToolParam(
            name = "fullShortUrl",
            description = "短链接地址，例如 '127.0.0.1:8068/abc123'（不含 http://）"
        ) fullShortUrl: String?,
        @ToolParam(
            name = "gid",
            description = "该短链所属的分组标识"
        ) gid: String?,
        @ToolParam(
            name = "startDate",
            description = "统计开始日期，格式 yyyy-MM-dd"
        ) startDate: String?,
        @ToolParam(
            name = "endDate",
            description = "统计结束日期，格式 yyyy-MM-dd"
        ) endDate: String?,
        runtimeContext: RuntimeContext?,
    ): String {
        return runAsUser(runtimeContext, "get_link_stats", "查询失败") {
            val reqDTO = LinkStatsReqDTO()
            reqDTO.fullShortUrl = fullShortUrl
            reqDTO.gid = gid
            reqDTO.startDate = startDate
            reqDTO.endDate = endDate
            reqDTO.enableStatus = 0

            val stats = linkStatsService.oneShortLinkStats(reqDTO)!!

            val result = LinkedHashMap<String, Any?>()
            result["fullShortUrl"] = fullShortUrl
            result["dateRange"] = "$startDate ~ $endDate"
            result["pv"] = stats.pv
            result["uv"] = stats.uv
            result["uip"] = stats.uip
            result["daily"] = stats.daily
            result["hourStats"] = stats.hourStats
            result["weekdayStats"] = stats.weekdayStats
            result["localeCnStats"] = stats.localeCnStats
            result["browserStats"] = stats.browserStats
            result["osStats"] = stats.osStats
            result["deviceStats"] = stats.deviceStats
            result["networkStats"] = stats.networkStats
            result["uvTypeStats"] = stats.uvTypeStats
            result["topIpStats"] = stats.topIpStats

            JSON.toJSONString(result)
        }
    }

    /**
     * 查询某分组下所有短链的聚合统计
     */
    @Tool(
        name = "get_group_stats",
        description = "查询某个分组下所有短链接在指定日期范围内的聚合统计数据。" +
            "当用户询问某个分组/类别的整体数据表现时使用此工具。" +
            "如果用户没有指定分组，可以先用 list_groups 工具获取分组列表。"
    )
    fun getGroupStats(
        @ToolParam(
            name = "gid",
            description = "分组标识"
        ) gid: String?,
        @ToolParam(
            name = "startDate",
            description = "统计开始日期，格式 yyyy-MM-dd"
        ) startDate: String?,
        @ToolParam(
            name = "endDate",
            description = "统计结束日期，格式 yyyy-MM-dd"
        ) endDate: String?,
        runtimeContext: RuntimeContext?,
    ): String {
        return runAsUser(runtimeContext, "get_group_stats", "查询失败") {
            val reqDTO = GroupStatsReqDTO()
            reqDTO.gid = gid
            reqDTO.startDate = startDate
            reqDTO.endDate = endDate

            val stats = linkStatsService.groupShortLinkStats(reqDTO)!!

            val result = LinkedHashMap<String, Any?>()
            result["gid"] = gid
            result["dateRange"] = "$startDate ~ $endDate"
            result["pv"] = stats.pv
            result["uv"] = stats.uv
            result["uip"] = stats.uip
            result["daily"] = stats.daily
            result["hourStats"] = stats.hourStats
            result["weekdayStats"] = stats.weekdayStats
            result["localeCnStats"] = stats.localeCnStats
            result["browserStats"] = stats.browserStats
            result["osStats"] = stats.osStats
            result["deviceStats"] = stats.deviceStats
            result["networkStats"] = stats.networkStats
            result["uvTypeStats"] = stats.uvTypeStats

            JSON.toJSONString(result)
        }
    }

    /**
     * 横向对比同一分组下多条短链的表现
     */
    @Tool(
        name = "compare_links",
        description = "横向对比某个分组下多条短链接在指定日期范围内的表现，" +
            "返回每条短链的 PV、UV、UIP 等核心指标排名。" +
            "当用户询问'哪条链接表现最好/最差'、'链接对比'时使用此工具。"
    )
    fun compareLinks(
        @ToolParam(
            name = "gid",
            description = "分组标识"
        ) gid: String?,
        @ToolParam(
            name = "startDate",
            description = "统计开始日期，格式 yyyy-MM-dd"
        ) startDate: String?,
        @ToolParam(
            name = "endDate",
            description = "统计结束日期，格式 yyyy-MM-dd"
        ) endDate: String?,
        runtimeContext: RuntimeContext?,
    ): String {
        return runAsUser(runtimeContext, "compare_links", "查询失败") {
            val pageReq = LinkPageReqDTO()
            pageReq.gid = gid
            pageReq.current = 1L
            pageReq.size = 20L
            pageReq.orderTag = "totalPv"

            val page = linkService.pageLink(pageReq)
            val links = page.records

            val comparison = ArrayList<MutableMap<String, Any?>>()
            for (link in links) {
                val statsReq = LinkStatsReqDTO()
                statsReq.fullShortUrl = link.fullShortUrl
                statsReq.gid = gid
                statsReq.startDate = startDate
                statsReq.endDate = endDate
                statsReq.enableStatus = 0

                val stats = linkStatsService.oneShortLinkStats(statsReq)!!

                val row = LinkedHashMap<String, Any?>()
                row["fullShortUrl"] = link.fullShortUrl
                row["originUrl"] = link.originUrl
                row["describe"] = link.describe
                row["pv"] = stats.pv
                row["uv"] = stats.uv
                row["uip"] = stats.uip
                comparison.add(row)
            }

            // 按 PV 降序排序
            comparison.sortWith { a, b -> Integer.compare(b["pv"] as Int, a["pv"] as Int) }

            val result = LinkedHashMap<String, Any?>()
            result["gid"] = gid
            result["dateRange"] = "$startDate ~ $endDate"
            result["totalLinks"] = links.size
            result["links"] = comparison

            JSON.toJSONString(result)
        }
    }

    /**
     * 列出用户的所有分组
     */
    @Tool(
        name = "list_groups",
        description = "列出当前用户的所有短链接分组，返回分组标识（gid）和分组名称。" +
            "当用户没有指定具体分组、或需要查看有哪些分组时使用此工具。"
    )
    fun listGroups(runtimeContext: RuntimeContext?): String {
        return runAsUser(runtimeContext, "list_groups", "查询失败") {
            val groups = groupService.listGroup()
            val result = groups.map { g ->
                val m = LinkedHashMap<String, Any?>()
                m["gid"] = g.gid
                m["name"] = g.name
                m
            }
            JSON.toJSONString(result)
        }
    }

    private fun runAsUser(
        runtimeContext: RuntimeContext?,
        operation: String,
        failureMessage: String,
        action: () -> String,
    ): String {
        val username = runtimeContext?.userId
        if (username == null || username.isBlank()) {
            return errorResponse("用户未登录")
        }
        val previousUsername = UserContext.getUsername()
        UserContext.setUsername(username)
        try {
            return action()
        } catch (ex: Exception) {
            log.error("AI tool {} error", operation, ex)
            return errorResponse(failureMessage)
        } finally {
            if (previousUsername == null) {
                UserContext.removeUser()
            } else {
                UserContext.setUsername(previousUsername)
            }
        }
    }

    private fun errorResponse(message: String): String =
        JSON.toJSONString(mapOf("error" to message))

    companion object {
        private val log = LoggerFactory.getLogger(StatsTools::class.java)
    }
}
