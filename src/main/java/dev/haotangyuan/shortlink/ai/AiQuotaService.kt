package dev.haotangyuan.shortlink.ai

import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.AI_CHAT_DAILY_KEY
import org.springframework.beans.factory.annotation.Value
import org.springframework.core.io.ClassPathResource
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.DefaultRedisScript
import org.springframework.scripting.support.ResourceScriptSource
import org.springframework.stereotype.Component
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * AI 对话的按用户每日额度，控制模型调用费用
 *
 * 按对话请求计数，不按模型调用次数计（一次对话最多调用模型 max-iters 次）。
 * 请求发出后即计数，模型调用失败或用户中途停止都不退回。
 */
@Component
class AiQuotaService(
    private val stringRedisTemplate: StringRedisTemplate,
    @param:Value($$"${short-link.ai.daily-limit:20}") val dailyLimit: Long,
) {

    /**
     * 占用一次额度，今日额度已用完时返回 false。dailyLimit <= 0 表示不限制
     */
    fun tryAcquire(username: String): Boolean {
        if (dailyLimit <= 0) {
            return true
        }
        val today = LocalDate.now(ZONE).format(DateTimeFormatter.BASIC_ISO_DATE)
        val result = stringRedisTemplate.execute(
            SCRIPT,
            listOf(String.format(AI_CHAT_DAILY_KEY, today, username)),
            dailyLimit.toString(),
            COUNTER_TTL_SECONDS.toString(),
        )
        return result == 1L
    }

    private companion object {
        private val ZONE: ZoneId = ZoneId.of("Asia/Shanghai")

        /** key 名里带日期，过期时间只要超过一天即可 */
        private const val COUNTER_TTL_SECONDS = 2 * 24 * 3600L

        private val SCRIPT = DefaultRedisScript<Long>().apply {
            setScriptSource(ResourceScriptSource(ClassPathResource("lua/ai_quota.lua")))
            resultType = Long::class.javaObjectType
        }
    }
}
