package dev.haotangyuan.shortlink.common.config

import dev.haotangyuan.shortlink.common.bloom.RedisBloomFilter
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.SHORT_URI_BLOOM_FILTER_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.USERNAME_BLOOM_FILTER_KEY
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.data.redis.core.StringRedisTemplate

/**
 * 布隆过滤器配置。过滤器不存在时由 BloomFilterInitializer 在启动时创建并从数据库回填
 *
 * @author haotangyuan
 */
@Configuration
class BloomFilterConfiguration {

    /** 防止用户注册查询数据库的布隆过滤器 */
    @Bean
    fun userRegisterCachePenetrationBloomFilter(stringRedisTemplate: StringRedisTemplate): RedisBloomFilter =
        RedisBloomFilter(USERNAME_BLOOM_FILTER_KEY, stringRedisTemplate)

    /** 防止短链接跳转查询数据库的布隆过滤器 */
    @Bean
    fun shortUriCreateCachePenetrationBloomFilter(stringRedisTemplate: StringRedisTemplate): RedisBloomFilter =
        RedisBloomFilter(SHORT_URI_BLOOM_FILTER_KEY, stringRedisTemplate)
}
