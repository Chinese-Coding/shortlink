package dev.haotangyuan.shortlink.vo

/**
 * 短链接访问设备监控响应参数
 *
 * @author haotangyuan
 */
data class LinkStatsDeviceVO(
    /**
     * 统计
     */
    var cnt: Int? = null,

    /**
     * 设备类型
     */
    var device: String? = null,

    /**
     * 占比
     */
    var ratio: Double? = null,
)
