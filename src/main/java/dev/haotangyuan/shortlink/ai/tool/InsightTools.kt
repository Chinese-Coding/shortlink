package dev.haotangyuan.shortlink.ai.tool

import com.alibaba.fastjson2.JSON
import dev.haotangyuan.shortlink.common.biz.user.UserContext
import dev.haotangyuan.shortlink.dto.req.GroupStatsReqDTO
import dev.haotangyuan.shortlink.dto.req.LinkPageReqDTO
import dev.haotangyuan.shortlink.service.LinkService
import dev.haotangyuan.shortlink.service.LinkStatsService
import io.agentscope.core.agent.RuntimeContext
import io.agentscope.core.tool.Tool
import io.agentscope.core.tool.ToolParam
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.util.Date
import kotlin.math.abs

/**
 * AI 洞察分析工具
 * <p>
 * 提供异常检测和链接健康检查等运营洞察能力，帮助 Agent 发现数据中的问题和机会。
 *
 * @author: haotangyuan
 */
@Component
class InsightTools(
    private val linkStatsService: LinkStatsService,
    private val linkService: LinkService,
) {

    /**
     * 检测流量数据异常
     */
    @Tool(
        name = "detect_anomalies",
        description = "检测指定分组在指定日期范围内的流量异常事件。" +
            "包括：PV 环比下降超过 50%、UV 环比飙升超过 100%、连续多日零流量等。" +
            "当用户问'流量有没有异常'、'点击量为什么下降'等问题时使用此工具。"
    )
    fun detectAnomalies(
        @ToolParam(
            name = "gid",
            description = "分组标识"
        ) gid: String?,
        @ToolParam(
            name = "startDate",
            description = "检测开始日期，格式 yyyy-MM-dd"
        ) startDate: String?,
        @ToolParam(
            name = "endDate",
            description = "检测结束日期，格式 yyyy-MM-dd"
        ) endDate: String?,
        runtimeContext: RuntimeContext?,
    ): String {
        return runAsUser(runtimeContext, "detect_anomalies", "检测失败") {
            val reqDTO = GroupStatsReqDTO()
            reqDTO.gid = gid
            reqDTO.startDate = startDate
            reqDTO.endDate = endDate

            val stats = linkStatsService.groupShortLinkStats(reqDTO)!!
            val daily = stats.daily

            if (daily == null || daily.size < 2) {
                return@runAsUser "{\"message\": \"数据不足，无法进行异常检测（至少需要 2 天的数据）\"}"
            }

            val anomalies = ArrayList<Map<String, Any?>>()

            for (i in 1 until daily.size) {
                val prev = daily[i - 1]
                val curr = daily[i]

                val prevPv = prev.pv ?: 0
                val currPv = curr.pv ?: 0
                val prevUv = prev.uv ?: 0
                val currUv = curr.uv ?: 0

                // PV 环比下降超过 50%
                if (prevPv > 0) {
                    val pvChange = (currPv - prevPv).toDouble() / prevPv
                    if (pvChange < -0.5) {
                        val anomaly = LinkedHashMap<String, Any?>()
                        anomaly["type"] = "PV骤降"
                        anomaly["date"] = curr.date
                        anomaly["detail"] = String.format(
                            "PV 从 %d 降至 %d（环比下降 %.1f%%）",
                            prevPv, currPv, abs(pvChange) * 100
                        )
                        anomaly["severity"] = if (pvChange < -0.7) "high" else "medium"
                        anomalies.add(anomaly)
                    }
                }

                // UV 环比飙升超过 100%
                if (prevUv > 0 && currUv > 0) {
                    val uvChange = (currUv - prevUv).toDouble() / prevUv
                    if (uvChange > 1.0) {
                        val anomaly = LinkedHashMap<String, Any?>()
                        anomaly["type"] = "UV飙升"
                        anomaly["date"] = curr.date
                        anomaly["detail"] = String.format(
                            "UV 从 %d 升至 %d（环比上升 %.1f%%）",
                            prevUv, currUv, uvChange * 100
                        )
                        anomaly["severity"] = if (uvChange > 2.0) "high" else "medium"
                        anomalies.add(anomaly)
                    }
                }
            }

            // 检测连续零流量（连续 3 天及以上 PV=0）
            var zeroStreak = 0
            var streakStart: String? = null
            for (i in daily.indices) {
                val day = daily[i]
                val pv = day.pv ?: 0
                if (pv == 0) {
                    if (zeroStreak == 0) {
                        streakStart = day.date
                    }
                    zeroStreak++
                } else {
                    if (zeroStreak >= 3) {
                        val anomaly = LinkedHashMap<String, Any?>()
                        anomaly["type"] = "连续零流量"
                        anomaly["date"] = "$streakStart ~ ${daily[i - 1].date}"
                        anomaly["detail"] = String.format("连续 %d 天零访问量", zeroStreak)
                        anomaly["severity"] = "high"
                        anomalies.add(anomaly)
                    }
                    zeroStreak = 0
                }
            }
            if (zeroStreak >= 3) {
                val anomaly = LinkedHashMap<String, Any?>()
                anomaly["type"] = "连续零流量"
                anomaly["date"] = "$streakStart ~ ${daily[daily.size - 1].date}"
                anomaly["detail"] = String.format("连续 %d 天零访问量", zeroStreak)
                anomaly["severity"] = "high"
                anomalies.add(anomaly)
            }

            val result = LinkedHashMap<String, Any?>()
            result["gid"] = gid
            result["dateRange"] = "$startDate ~ $endDate"
            result["totalDays"] = daily.size
            result["anomalyCount"] = anomalies.size
            result["anomalies"] = anomalies

            if (anomalies.isEmpty()) {
                result["message"] = "未检测到明显异常，数据表现平稳"
            }

            JSON.toJSONString(result)
        }
    }

    /**
     * 检查链接健康状态
     */
    @Tool(
        name = "get_link_health",
        description = "检查指定分组下所有短链接的健康状态，识别以下问题：\n" +
            "1. 已过期链接（validDate < 当前时间）\n" +
            "2. 已禁用链接（enableStatus != 0）\n" +
            "3. 零点击僵尸链接（历史总 PV = 0）\n" +
            "当用户问'有没有失效链接'、'检查链接健康'、'清理僵尸链接'时使用此工具。"
    )
    fun getLinkHealth(
        @ToolParam(
            name = "gid",
            description = "分组标识"
        ) gid: String?,
        runtimeContext: RuntimeContext?,
    ): String {
        return runAsUser(runtimeContext, "get_link_health", "检查失败") {
            val pageReq = LinkPageReqDTO()
            pageReq.gid = gid
            pageReq.current = 1L
            pageReq.size = 100L

            val page = linkService.pageLink(pageReq)
            val links = page.records

            val now = Date()
            val expired = ArrayList<Map<String, Any?>>()
            val zeroTraffic = ArrayList<Map<String, Any?>>()
            val totalLinks = page.total
            var healthyCount = 0

            for (link in links) {
                var hasIssue = false

                // 检查过期
                val validDate = link.validDate
                if (link.validDateType == 1 && validDate != null && validDate.before(now)) {
                    val item = LinkedHashMap<String, Any?>()
                    item["fullShortUrl"] = link.fullShortUrl
                    item["originUrl"] = link.originUrl
                    item["describe"] = link.describe
                    item["validDate"] = validDate.toString()
                    item["issue"] = "已过期"
                    expired.add(item)
                    hasIssue = true
                }

                // 检查零流量
                val totalPv = link.totalPv ?: 0
                if (totalPv == 0) {
                    val item = LinkedHashMap<String, Any?>()
                    item["fullShortUrl"] = link.fullShortUrl
                    item["originUrl"] = link.originUrl
                    item["describe"] = link.describe
                    item["createTime"] = link.createTime
                    item["issue"] = "零点击"
                    zeroTraffic.add(item)
                    hasIssue = true
                }

                if (!hasIssue) {
                    healthyCount++
                }
            }

            val result = LinkedHashMap<String, Any?>()
            result["gid"] = gid
            result["totalLinks"] = totalLinks
            result["checkedLinks"] = links.size
            result["truncated"] = totalLinks > links.size
            result["healthyCount"] = healthyCount
            result["expiredLinks"] = expired
            result["expiredCount"] = expired.size
            result["zeroTrafficLinks"] = zeroTraffic
            result["zeroTrafficCount"] = zeroTraffic.size

            if (expired.isEmpty() && zeroTraffic.isEmpty()) {
                result["message"] = "所有链接状态健康，无异常"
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
        if (username.isNullOrBlank()) {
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
        private val log = LoggerFactory.getLogger(InsightTools::class.java)
    }
}
