package dev.haotangyuan.shortlink.common.config

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.stereotype.Component

/**
 * 注册邮箱验证码配置，前缀 `short-link.mail-verify`
 */
@Component
@ConfigurationProperties(prefix = "short-link.mail-verify")
class MailVerifyProperties {
    /**
     * 是否开启。关闭时注册不要求验证码，发送接口也不可用
     */
    var enable: Boolean = false

    /**
     * 发件人地址，为空时使用 spring.mail.username
     */
    var from: String = ""

    /**
     * 验证码有效期，单位：秒
     */
    var codeTtlSeconds: Long = 300

    /**
     * 同一邮箱两次发送的最小间隔，单位：秒
     */
    var resendIntervalSeconds: Long = 60

    /**
     * 验证码最多可输错的次数，达到后验证码作废
     */
    var maxAttempts: Int = 5

    /**
     * 同一 IP 每天最多发送次数
     */
    var ipDailyLimit: Long = 10

    /**
     * 全站每天最多发送次数
     */
    var globalDailyLimit: Long = 200
}
