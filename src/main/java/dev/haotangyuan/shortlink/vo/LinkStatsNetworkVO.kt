package dev.haotangyuan.shortlink.vo

/**
 * 短链接访问网络监控响应参数
 *
 * @author haotangyuan
 */
data class LinkStatsNetworkVO(
    /**
     * 统计
     */
    var cnt: Int? = null,

    /**
     * 访问网络
     */
    var network: String? = null,

    /**
     * 占比
     */
    var ratio: Double? = null,
)
