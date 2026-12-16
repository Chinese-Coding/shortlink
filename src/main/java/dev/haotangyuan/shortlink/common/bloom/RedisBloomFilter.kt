package dev.haotangyuan.shortlink.common.bloom

import org.springframework.core.io.ClassPathResource
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.DefaultRedisScript
import org.springframework.scripting.support.ResourceScriptSource

/**
 * 基于 RedisBloom（Redis 8 内置的 BF.* 命令）的布隆过滤器
 *
 * 之前用的 Redisson RBloomFilter 在客户端计算哈希，再用一组 SETBIT/GETBIT 操作 Redis 里的 bitmap，
 * 数据格式只有 Redisson 能读。RedisBloom 是 Redis 原生的数据类型，一条命令在服务端完成，C# 版也能直接共用同一个 key。
 *
 * 命令通过 Lua 脚本执行：项目里 StringRedisTemplate 的底层连接是 Redisson，
 * 它的 execute(command) 只能执行有同名 Java 方法的命令，发不了 BF.ADD 这类模块命令。
 *
 * 过滤器不存在（还没回填，或 Redis 数据被清空）时：[contains] 返回 true，退化为查空值缓存和数据库；
 * [add] 不做任何事，等下次启动由 [BloomFilterInitializer] 从数据库回填。这样不会把已存在的数据误判为不存在。
 */
class RedisBloomFilter(
    val key: String, private val stringRedisTemplate: StringRedisTemplate
) {

    /** 可能存在返回 true，一定不存在返回 false。过滤器不存在时返回 true */
    fun contains(item: String): Boolean = execute(OP_EXISTS, item) != 0L

    /** 加入元素，重复加入没有影响 */
    fun add(item: String) {
        execute(OP_ADD, item)
    }

    /** 创建过滤器：误判率 0.1%，初始容量一百万，写满后自动扩容。key 已存在时 Redis 报错 */
    fun reserve() {
        execute(OP_RESERVE, ERROR_RATE.toString(), INITIAL_CAPACITY.toString())
    }

    /** 批量加入，用于启动回填。单批数量由调用方控制，Lua 的 unpack 对参数个数有上限 */
    fun addAll(items: Collection<String>) {
        if (items.isNotEmpty()) {
            execute(OP_MADD, *items.toTypedArray())
        }
    }

    private fun execute(op: String, vararg args: String): Long? =
        stringRedisTemplate.execute(SCRIPT, listOf(key), op, *args)

    companion object {
        const val ERROR_RATE = 0.001
        const val INITIAL_CAPACITY = 1_000_000L

        private const val OP_RESERVE = "reserve"
        private const val OP_EXISTS = "exists"
        private const val OP_ADD = "add"
        // madd: Multi ADD
        private const val OP_MADD = "madd"
        private const val BLOOM_FILTER_LUA_PATH = "lua/bloom_filter.lua"

        private val SCRIPT: DefaultRedisScript<Long> = DefaultRedisScript<Long>().apply {
            setScriptSource(ResourceScriptSource(ClassPathResource(BLOOM_FILTER_LUA_PATH)))
            resultType = Long::class.javaObjectType
        }
    }
}
