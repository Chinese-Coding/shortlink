package dev.haotangyuan.shortlink.common.config

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.stereotype.Component

/**
 * 用户操作流量风控配置文件
 *
 * @author haotangyuan
 */
@Component
@ConfigurationProperties(prefix = "short-link.flow-limit")
class UserFlowRiskControlConfiguration {
    /**
     * 是否开启用户流量风控验证
     */
    var enable: Boolean? = null

    /**
     * 流量风控时间窗口，单位：秒
     */
    var timeWindow: String? = null

    /**
     * 流量风控时间窗口内可访问次数
     */
    var maxAccessCount: Long? = null

    override fun toString(): String =
        "UserFlowRiskControlConfiguration(enable=$enable, timeWindow=$timeWindow, maxAccessCount=$maxAccessCount)"
}
