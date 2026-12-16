package dev.haotangyuan.shortlink.common.bloom

import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.SmartInitializingSingleton
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Component
import javax.sql.DataSource

/**
 * 启动时检查布隆过滤器，不存在就从数据库回填
 *
 * 首次部署、从 Redisson 版本升级、Redis 数据被清空时，过滤器都不存在。
 * 在所有单例创建完、内嵌 Web 服务器启动之前执行，回填完成前不会接收请求。
 *
 * 先写到临时 key，全部写完再 RENAME 成正式 key。
 * 如果直接写正式 key，回填中途进程退出会留下一个只填了一部分的过滤器，下次启动看到 key 已存在就不再回填，
 * 没填进去的短链接会一直被判为不存在。
 *
 * 回填期间其他实例写入正式 key 的元素会被 RENAME 覆盖，所以多实例部署时，升级要先只启动一个实例。
 */
@Component
class BloomFilterInitializer(
    private val shortUriCreateCachePenetrationBloomFilter: RedisBloomFilter,
    private val userRegisterCachePenetrationBloomFilter: RedisBloomFilter,
    private val stringRedisTemplate: StringRedisTemplate,
    private val dataSource: DataSource,
) : SmartInitializingSingleton {

    override fun afterSingletonsInstantiated() {
        rebuildIfMissing(shortUriCreateCachePenetrationBloomFilter, "SELECT full_short_url FROM t_link WHERE full_short_url IS NOT NULL")
        rebuildIfMissing(userRegisterCachePenetrationBloomFilter, "SELECT username FROM t_user WHERE username IS NOT NULL")
    }

    private fun rebuildIfMissing(filter: RedisBloomFilter, sql: String) {
        if (stringRedisTemplate.hasKey(filter.key) == true) {
            return
        }
        val building = RedisBloomFilter(filter.key + BUILDING_SUFFIX, stringRedisTemplate)
        // 上次回填中途退出可能留下临时 key
        stringRedisTemplate.delete(building.key)
        try {
            building.reserve()
        } catch (ex: Exception) {
            throw IllegalStateException("创建布隆过滤器失败，需要 Redis 8 或加载了 RedisBloom 模块的 Redis: ${filter.key}", ex)
        }

        var total = 0
        val batch = ArrayList<String>(BATCH_SIZE)
        dataSource.connection.use { conn ->
            conn.createStatement().use { statement ->
                statement.fetchSize = BATCH_SIZE
                statement.executeQuery(sql).use { rs ->
                    while (rs.next()) {
                        batch.add(rs.getString(1))
                        if (batch.size == BATCH_SIZE) {
                            building.addAll(batch)
                            total += batch.size
                            batch.clear()
                        }
                    }
                }
            }
        }
        building.addAll(batch)
        total += batch.size

        stringRedisTemplate.rename(building.key, filter.key)
        log.info("布隆过滤器 {} 已从数据库回填 {} 条", filter.key, total)
    }

    private companion object {
        val log: Logger = LoggerFactory.getLogger(BloomFilterInitializer::class.java)

        const val BUILDING_SUFFIX = ":building"

        /** 每批 BF.MADD 的元素数，远低于 Lua unpack 的参数上限 */
        const val BATCH_SIZE = 1000
    }
}
