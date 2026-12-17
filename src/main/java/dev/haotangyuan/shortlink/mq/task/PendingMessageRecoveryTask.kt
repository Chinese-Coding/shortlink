package dev.haotangyuan.shortlink.mq.task

import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.SHORT_LINK_STATS_STREAM_GROUP_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.SHORT_LINK_STATS_STREAM_TOPIC_KEY
import dev.haotangyuan.shortlink.mq.consumer.LinkStatsSaveConsumer
import jakarta.annotation.PostConstruct
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.core.io.ClassPathResource
import org.springframework.data.redis.connection.stream.MapRecord
import org.springframework.data.redis.connection.stream.RecordId
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.DefaultRedisScript
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.scripting.support.ResourceScriptSource
import org.springframework.stereotype.Component
import java.time.Duration

/**
 * Pending 消息恢复任务（单线程定时巡检）
 *
 * @author: haotangyuan
 */
@Component
class PendingMessageRecoveryTask(
    private val stringRedisTemplate: StringRedisTemplate,
    private val consumer: LinkStatsSaveConsumer,
    @param:Value($$"${short-link.stats.consumer-instance-id:${HOSTNAME:local}}")
    private val consumerInstanceId: String,
) {
    private var autoClaimScript: DefaultRedisScript<List<*>>? = null

    @PostConstruct
    fun initScript() {
        autoClaimScript = DefaultRedisScript<List<*>>().apply {
            resultType = List::class.java
            setScriptSource(ResourceScriptSource(ClassPathResource(STREAM_XAUTOCLAIM_LUA_PATH)))
        }
    }

    @Scheduled(fixedRate = 30_000) // 每 30 秒检查一次
    fun recoverPendingMessages() {
        try {
            // 从上次的游标继续扫描待确认列表（PEL）。0-0 表示从头扫描。
            val startId = stringRedisTemplate.opsForValue().get(RECOVER_CURSOR_KEY)
                ?.takeIf { it.isNotBlank() } ?: "0-0"

            val consumerName = "stats-recoverer-$consumerInstanceId"

            // XAUTOCLAIM 将符合空闲时间条件的消息转交给当前实例的恢复消费者。
            val res = stringRedisTemplate.execute(
                checkNotNull(autoClaimScript),
                listOf(SHORT_LINK_STATS_STREAM_TOPIC_KEY),
                // ARGV:
                SHORT_LINK_STATS_STREAM_GROUP_KEY,
                consumerName,
                MIN_IDLE_MS.toString(),
                startId,
                MAX_CLAIM_COUNT.toString(),
            )

            if (res == null || res.size < 2) {
                log.debug("PEL 巡检: 无消息需要补偿，跳过本轮")
                return
            }
            // Redis 依次返回下一轮游标、认领到的消息和已清除的消息 ID。这里读取前两项。
            val nextStart = deserializeString(res[0])
            val entriesRaw = res[1] as List<*>?

            if (entriesRaw.isNullOrEmpty()) {
                log.debug("PEL 巡检: 本轮未认领到消息，nextStart={}", nextStart)
                // 本批可能只扫到了尚未超时的消息，仍需保存游标继续扫描后续条目。
                if (!nextStart.isNullOrEmpty() && nextStart != startId) {
                    stringRedisTemplate.opsForValue().set(RECOVER_CURSOR_KEY, nextStart)
                }
                return
            }

            val recovered = recoverEntries(entriesRaw)

            // 保存 Redis 返回的游标。如果已扫到末尾，下次从 0-0 重新扫描。
            // 正常情况下，Redis 会返回有效游标，所以这是针对异常返回的防御性判断
            if (!nextStart.isNullOrEmpty()) {
                stringRedisTemplate.opsForValue().set(RECOVER_CURSOR_KEY, nextStart)
            }
            log.info("PEL 巡检: 通过 XAUTOCLAIM 恢复 {} 条超时消息，下一起始点={}", recovered, nextStart)
        } catch (e: Exception) {
            log.error("PEL 恢复任务执行失败", e)
        }
    }

    /**
     * 逐条交给正常消费者处理认领到的消息，返回成功恢复的条数
     */
    private fun recoverEntries(entriesRaw: List<*>): Int {
        var recovered = 0
        for (raw in entriesRaw) {
            if (raw !is List<*> || raw.size < 2) {
                continue
            }
            val id = deserializeString(raw[0])
            val map = convertFlatToMap(raw[1] as List<*>?)

            try {
                // 保留原消息 ID，复用正常消费者的幂等检查、入库和 ACK 流程。
                val record = MapRecord.create(SHORT_LINK_STATS_STREAM_TOPIC_KEY, map).withId(RecordId.of(id))
                consumer.onMessage(record)
                recovered++
            } catch (e: Exception) {
                // 未 ACK 的消息仍留在 PEL。记录这条的失败后，继续处理本批剩余消息。
                log.error("恢复 Pending 消息失败: {}", id, e)
            }
        }
        return recovered
    }

    /**
     * 将 Redis Stream 字段值转换为 Map，输入格式为 [field1, value1, field2, value2, ...]
     */
    private fun convertFlatToMap(kvs: List<*>?): Map<String, String> {
        if (kvs.isNullOrEmpty()) {
            return emptyMap()
        }
        val result = LinkedHashMap<String, String>(kvs.size / 2 + 1)
        var i = 0
        while (i + 1 < kvs.size) {
            val key = deserializeString(kvs[i])
            val value = deserializeString(kvs[i + 1])
            if (key != null && value != null) {
                result[key] = value
            }
            i += 2
        }
        return result
    }

    private fun deserializeString(obj: Any?): String? = when (obj) {
        null -> null
        is String -> obj
        // 区别在于编码规则从哪来。getStringSerializer().deserialize(bytes) 跟随 StringRedisTemplate 当前配置的序列化器。
        // String(bytes, Charsets.UTF_8) 则明确规定这段数据按 UTF-8 解码。
        // 如果这里的数据约定就是 UTF-8，直接用 Kotlin 的写法也合理。
        // 这么看的话, 让 `redis` 去解析从 redis 返回的值倒显得合理.
        is ByteArray -> stringRedisTemplate.stringSerializer.deserialize(obj)
        else -> obj.toString()
    }

    companion object {
        private val log = LoggerFactory.getLogger(PendingMessageRecoveryTask::class.java)
        private const val STREAM_XAUTOCLAIM_LUA_PATH = "lua/stream_xautoclaim_recover.lua"
        private const val RECOVER_CURSOR_KEY = "short-link:stats-stream:recover-cursor"
        private val MIN_IDLE_MS = Duration.ofMinutes(2).toMillis()
        private const val MAX_CLAIM_COUNT = 200
    }
}
