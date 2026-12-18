package dev.haotangyuan.shortlink.vo

/**
 * 短链接访客监控响应参数
 *
 * @author haotangyuan
 */
data class LinkStatsUvVO(
    /**
     * 统计
     */
    var cnt: Int? = null,

    /**
     * 访客类型
     */
    var uvType: String? = null,

    /**
     * 占比
     */
    var ratio: Double? = null,
)
