package dev.haotangyuan.shortlink.vo

/**
 * 短链接地区监控响应参数
 *
 * @author haotangyuan
 */
data class LinkStatsLocaleCNVO(
    /**
     * 统计
     */
    var cnt: Int? = null,

    /**
     * 地区
     */
    var locale: String? = null,

    /**
     * 占比
     */
    var ratio: Double? = null,
)
