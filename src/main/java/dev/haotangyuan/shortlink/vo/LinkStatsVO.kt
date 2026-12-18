package dev.haotangyuan.shortlink.vo

/**
 * 短链接监控响应参数
 *
 * @author haotangyuan
 */
data class LinkStatsVO(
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

    /**
     * 基础访问详情
     */
    var daily: MutableList<LinkStatsAccessDailyVO>? = null,

    /**
     * 地区访问详情
     */
    var localeCnStats: MutableList<LinkStatsLocaleCNVO>? = null,

    /**
     * 小时访问详情
     */
    var hourStats: MutableList<Int>? = null,

    /**
     * 高频访问IP详情
     */
    var topIpStats: MutableList<LinkStatsTopIpVO>? = null,

    /**
     * 一周访问详情
     */
    var weekdayStats: MutableList<Int>? = null,

    /**
     * 浏览器访问详情
     */
    var browserStats: MutableList<LinkStatsBrowserVO>? = null,

    /**
     * 操作系统访问详情
     */
    var osStats: MutableList<LinkStatsOsVO>? = null,

    /**
     * 访客访问类型详情
     */
    var uvTypeStats: MutableList<LinkStatsUvVO>? = null,

    /**
     * 访问设备类型详情
     */
    var deviceStats: MutableList<LinkStatsDeviceVO>? = null,

    /**
     * 访问网络类型详情
     */
    var networkStats: MutableList<LinkStatsNetworkVO>? = null,
)
