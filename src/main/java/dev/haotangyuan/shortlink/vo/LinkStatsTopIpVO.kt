package dev.haotangyuan.shortlink.vo

/**
 * 短链接高频访问 IP 监控响应参数
 *
 * @author haotangyuan
 */
data class LinkStatsTopIpVO(
    /**
     * 统计
     */
    var cnt: Int? = null,

    /**
     * IP
     */
    var ip: String? = null,
)
