package dev.haotangyuan.shortlink.common.constant

/**
 * Redis Key 常量类
 *
 * @author haotangyuan
 */
open class RedisKeyConstant {
    companion object {
        /**
         * 用户注册分布式锁
         * 格式：short-link:lock:user-register:{username}
         */
        const val LOCK_USER_REGISTER_KEY: String = "short-link:lock:user-register:"

        /**
         * 用户登录缓存标识
         * 格式：short-link:login:{token}
         */
        const val USER_LOGIN_KEY: String = "short-link:login:"

        /**
         * 注册邮箱验证码
         * 格式：short-link:mail-code:{mail} -> 6 位数字验证码
         */
        const val MAIL_CODE_KEY: String = "short-link:mail-code:%s"

        /**
         * 注册邮箱验证码输错次数，超过上限后验证码作废
         * 格式：short-link:mail-code:attempt:{mail}
         */
        const val MAIL_CODE_ATTEMPT_KEY: String = "short-link:mail-code:attempt:%s"

        /**
         * 同一邮箱的重发冷却标记
         * 格式：short-link:mail-code:cooldown:{mail}
         */
        const val MAIL_CODE_COOLDOWN_KEY: String = "short-link:mail-code:cooldown:%s"

        /**
         * 同一 IP 每天的发送次数
         * 格式：short-link:mail-code:ip:{yyyyMMdd}:{ip}
         */
        const val MAIL_CODE_IP_DAILY_KEY: String = "short-link:mail-code:ip:%s:%s"

        /**
         * 全站每天的发送次数，防止伪造 IP 绕过单 IP 限制耗光发信额度
         * 格式：short-link:mail-code:global:{yyyyMMdd}
         */
        const val MAIL_CODE_GLOBAL_DAILY_KEY: String = "short-link:mail-code:global:%s"

        /**
         * 分组创建分布式锁
         * 格式：short-link:lock:group-create:{username}
         */
        const val LOCK_GROUP_CREATE_KEY: String = "short-link:lock:group-create:%s"

        /**
         * 短链接跳转前缀 key
         * 格式：short-link:goto:{fullShortUrl}
         */
        const val GOTO_SHORT_LINK_KEY: String = "short-link:goto:%s"

        /**
         * 短链接空值跳转锁前缀 key
         * 格式：short-link:is-null:goto_{fullShortUrl}
         */
        const val GOTO_IS_NULL_SHORT_LINK_KEY: String = "short-link:is-null:goto_%s"

        /**
         * 短链接修改分组 ID 锁前缀 Key
         * 格式：short-link:lock:update-gid:{fullShortUrl}
         */
        const val LOCK_GID_UPDATE_KEY: String = "short-link:lock:update-gid:%s"

        /**
         * 短码号段分配全局 Key
         * 格式：short-link:allocation:global
         */
        const val SHORT_CODE_ALLOCATION_KEY: String = "short-link:allocation:global"

        /**
         * 短链接幂等操作锁前缀 key
         * 格式：short-link:idempotent:{messageId}
         */
        const val IDEMPOTENT_KEY_PREFIX: String = "short-link:idempotent:%s"

        /**
         * 短链接监控消息保存队列 Topic 缓存标识
         */
        const val SHORT_LINK_STATS_STREAM_TOPIC_KEY: String = "short-link:stats-stream"

        /**
         * 短链接监控消息保存队列 Group 缓存标识
         */
        const val SHORT_LINK_STATS_STREAM_GROUP_KEY: String = "short-link:stats-stream:only-group"

        /**
         * 被封禁用户的分组 gid 集合，跳转读库时检查，命中则不跳转
         * 格式：short-link:banned-gids (Set of gid)
         */
        const val BANNED_GID_KEY: String = "short-link:banned-gids"

        /**
         * 用户 GID 正向索引集合
         * 格式：short-link:user-gids:{username} (Set of gid)
         */
        const val USER_GIDS_KEY: String = "short-link:user-gids:%s"

        /**
         * Admin / Client 会话 Token 映射
         * 格式：short-link:session:{token} -> username
         */
        const val SESSION_KEY: String = "short-link:session:%s"

        /**
         * Core API 访问令牌映射（哈希值）
         * 格式：short-link:api-token-h:{sha256(token)} -> username
         */
        const val API_TOKEN_HASH_KEY: String = "short-link:api-token-h:%s"

        /**
         * 短链接 UV HyperLogLog 缓存标识
         * 格式：short-link:stats:uv:{v}:{fullShortUrl}
         * v = epochDay(Asia/Shanghai) % 2
         */
        const val STATS_UV_HLL_KEY: String = "short-link:stats:uv:%d:%s"

        /**
         * UV HLL 前缀（批量 PFCOUNT 使用）
         * 格式：short-link:stats:uv:{v}:
         */
        const val STATS_UV_PREFIX: String = "short-link:stats:uv:%d:"

        /**
         * 短链接 UIP HyperLogLog 缓存标识
         * 格式：short-link:stats:uip:{v}:{fullShortUrl}
         * v = epochDay(Asia/Shanghai) % 2
         */
        const val STATS_UIP_HLL_KEY: String = "short-link:stats:uip:%d:%s"

        /**
         * UIP HLL 前缀（批量 PFCOUNT 使用）
         * 格式：short-link:stats:uip:{v}:
         */
        const val STATS_UIP_PREFIX: String = "short-link:stats:uip:%d:"

        /**
         * UV 活跃集合 key（用于清理）
         * 格式：short-link:stats:uv:active:{v}
         * v = epochDay(Asia/Shanghai) % 2
         */
        const val STATS_UV_ACTIVE_KEY: String = "short-link:stats:uv:active:%d"

        /**
         * UIP 活跃集合 key（用于清理）
         * 格式：short-link:stats:uip:active:{v}
         * v = epochDay(Asia/Shanghai) % 2
         */
        const val STATS_UIP_ACTIVE_KEY: String = "short-link:stats:uip:active:%d"

        /**
         * 统计消息对应的 HLL 增量暂存。
         * 格式：short-link:stats:hll-delta:{messageId}:{dimension}
         */
        const val STATS_HLL_DELTA_KEY: String = "short-link:stats:hll-delta:%s:%s"

        /**
         * 短链接布隆过滤器（RedisBloom），跳转时过滤一定不存在的短链接。
         * 与 C# 版共用同一个 key
         */
        const val SHORT_URI_BLOOM_FILTER_KEY: String = "short-link:bloom:short-uri"

        /**
         * 用户名布隆过滤器（RedisBloom），注册时判断用户名是否已存在。
         * 与 C# 版共用同一个 key
         */
        const val USERNAME_BLOOM_FILTER_KEY: String = "short-link:bloom:username"

        /**
         * 用户当天的 AI 对话次数。
         * 格式：short-link:ai:daily:{yyyyMMdd}:{username}
         */
        const val AI_CHAT_DAILY_KEY: String = "short-link:ai:daily:%s:%s"
    }
}
