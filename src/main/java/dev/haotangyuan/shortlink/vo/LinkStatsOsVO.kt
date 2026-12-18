package dev.haotangyuan.shortlink.vo

/**
 * 短链接操作系统监控响应参数
 *
 * @author haotangyuan
 */
data class LinkStatsOsVO(
    /**
     * 统计
     */
    var cnt: Int? = null,

    /**
     * 操作系统
     */
    var os: String? = null,

    /**
     * 占比
     */
    var ratio: Double? = null,
)
