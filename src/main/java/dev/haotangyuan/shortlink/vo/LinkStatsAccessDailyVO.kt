package dev.haotangyuan.shortlink.vo

/**
 * 短链接基础访问监控响应参数
 *
 * @author haotangyuan
 */
data class LinkStatsAccessDailyVO(
    /**
     * 日期
     */
    var date: String? = null,

    /**
     * 访问量
     */
    var pv: Int? = null,

    /**
     * 独立访客数
     */
    var uv: Int? = null,

    /**
     * 独立IP数
     */
    var uip: Int? = null,
)
