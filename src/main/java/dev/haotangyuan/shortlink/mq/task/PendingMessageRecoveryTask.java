package dev.haotangyuan.shortlink.mq.task;

import dev.haotangyuan.shortlink.mq.consumer.LinkStatsSaveConsumer;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.core.io.ClassPathResource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scripting.support.ResourceScriptSource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.SHORT_LINK_STATS_STREAM_GROUP_KEY;
import static dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.SHORT_LINK_STATS_STREAM_TOPIC_KEY;

/**
 * Pending 消息恢复任务（单线程定时巡检）
 *
 * @author: haotangyuan
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PendingMessageRecoveryTask {

    private final StringRedisTemplate stringRedisTemplate;
    private final LinkStatsSaveConsumer consumer;

    private DefaultRedisScript<List<?>> autoClaimScript;
    private static final String STREAM_XAUTOCLAIM_LUA_PATH = "lua/stream_xautoclaim_recover.lua";
    private static final String RECOVER_CURSOR_KEY = "short-link:stats-stream:recover-cursor";
    private static final long MIN_IDLE_MS = Duration.ofMinutes(2).toMillis();
    private static final int MAX_CLAIM_COUNT = 200;


    @Value("${short-link.stats.consumer-instance-id:${HOSTNAME:local}}")
    private String consumerInstanceId;

    @PostConstruct
    public void initScript() {
        autoClaimScript = new DefaultRedisScript<>();
        autoClaimScript.setScriptSource(new ResourceScriptSource(new ClassPathResource(STREAM_XAUTOCLAIM_LUA_PATH)));
        autoClaimScript.setResultType((Class) List.class);
    }

    @Scheduled(fixedRate = 30000) // 每 30 秒检查一次
    public void recoverPendingMessages() {
        try {
            // 从上次的游标继续扫描待确认列表（PEL）。0-0 表示从头扫描。
            var startId = stringRedisTemplate.opsForValue().get(RECOVER_CURSOR_KEY);
            if (startId == null || startId.isBlank()) startId = "0-0";

            var consumerName = "stats-recoverer-" + consumerInstanceId;

            // XAUTOCLAIM 将符合空闲时间条件的消息转交给当前实例的恢复消费者。
            List<?> res = stringRedisTemplate.execute(
                    autoClaimScript,
                    Collections.singletonList(SHORT_LINK_STATS_STREAM_TOPIC_KEY),
                    // AGRV:
                    SHORT_LINK_STATS_STREAM_GROUP_KEY,
                    consumerName,
                    String.valueOf(MIN_IDLE_MS),
                    startId,
                    String.valueOf(MAX_CLAIM_COUNT)
            );

            if (res == null || res.size() < 2) {
                log.debug("PEL 巡检: 无消息需要补偿，跳过本轮");
                return;
            }
            // Redis 依次返回下一轮游标、认领到的消息和已清除的消息 ID。这里读取前两项。
            var nextStart = deserializeString(res.get(0));
            var entriesRaw = (List<?>) res.get(1);

            if (entriesRaw == null || entriesRaw.isEmpty()) {
                log.debug("PEL 巡检: 本轮未认领到消息，nextStart={}", nextStart);
                // 本批可能只扫到了尚未超时的消息，仍需保存游标继续扫描后续条目。
                if (nextStart != null && !nextStart.isEmpty() && !nextStart.equals(startId)) {
                    stringRedisTemplate.opsForValue().set(RECOVER_CURSOR_KEY, nextStart);
                }
                return;
            }

            int recovered = 0;
            for (var raw : entriesRaw) {
                if (!(raw instanceof List<?> item) || item.size() < 2) {
                    continue;
                }
                var id = deserializeString(item.get(0));
                var map = convertFlatToMap((List<?>) item.get(1));

                try {
                    // 保留原消息 ID，复用正常消费者的幂等检查、入库和 ACK 流程。
                    var record = MapRecord.create(SHORT_LINK_STATS_STREAM_TOPIC_KEY, map).withId(RecordId.of(id));
                    consumer.onMessage(record);
                    recovered++;
                } catch (Exception e) {
                    // 未 ACK 的消息仍留在 PEL。记录这条的失败后，继续处理本批剩余消息。
                    log.error("恢复 Pending 消息失败: {}", id, e);
                }
            }

            // 保存 Redis 返回的游标。如果已扫到末尾，下次从 0-0 重新扫描。
            // 正常情况下，Redis 会返回有效游标，所以这是针对异常返回的防御性判断
            if (nextStart != null && !nextStart.isEmpty()) {
                stringRedisTemplate.opsForValue().set(RECOVER_CURSOR_KEY, nextStart);
            }
            log.info("PEL 巡检: 通过 XAUTOCLAIM 恢复 {} 条超时消息，下一起始点={}", recovered, nextStart);
        } catch (Exception e) {
            log.error("PEL 恢复任务执行失败", e);
        }
    }

    /**
     * 将 Redis Stream 字段值转换为 Map，输入格式为 [field1, value1, field2, value2, ...]
     */
    private Map<String, String> convertFlatToMap(List<?> kvs) {
        if (kvs == null || kvs.isEmpty()) {
            return Collections.emptyMap();
        }
        var result = new LinkedHashMap<String, String>(kvs.size() / 2 + 1);
        for (var i = 0; i + 1 < kvs.size(); i += 2) {
            var key = deserializeString(kvs.get(i));
            var val = deserializeString(kvs.get(i + 1));
            if (key != null && val != null) {
                result.put(key, val);
            }
        }
        return result;
    }

    private String deserializeString(Object obj) {
        return switch (obj) {
            case null -> null;
            case String s -> s;
            // 区别在于编码规则从哪来。getStringSerializer().deserialize(bytes) 跟随 StringRedisTemplate 当前配置的序列化器。
            // new String(bytes, StandardCharsets.UTF_8) 则明确规定这段数据按 UTF-8 解码。
            // 如果这里的数据约定就是 UTF-8，直接用 Java 的写法也合理。
            // 这么看的话, 让 `redis` 去解析从 redis 返回的值倒显得合理.
            case byte[] bytes -> stringRedisTemplate.getStringSerializer().deserialize(bytes);
            default -> String.valueOf(obj);
        };
    }
}
