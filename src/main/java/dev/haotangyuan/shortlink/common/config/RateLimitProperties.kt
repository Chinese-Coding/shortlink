package dev.haotangyuan.shortlink.common.config

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.stereotype.Component

/**
 * 短链接系统限流配置文件
 *
 * @author haotangyuan
 */
@Component
@ConfigurationProperties(prefix = "short-link.rate-limit")
class RateLimitProperties {
    var create: DetailProperties? = DetailProperties()
    var redirect: DetailProperties? = DetailProperties()
    var stats: DetailProperties? = DetailProperties()

    override fun toString(): String =
        "RateLimitProperties(create=$create, redirect=$redirect, stats=$stats)"

    class DetailProperties {
        /**
         * 是否开启限流
         */
        var enable: Boolean? = true

        /**
         * 每秒钟允许通过的请求数
         */
        var rps: Double = 100.0

        /**
         * 获取令牌超时时间，单位：毫秒
         */
        var timeout: Int = 100

        override fun toString(): String =
            "RateLimitProperties.DetailProperties(enable=$enable, rps=$rps, timeout=$timeout)"
    }
}
