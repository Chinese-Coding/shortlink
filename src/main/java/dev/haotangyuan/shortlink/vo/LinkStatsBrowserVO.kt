package dev.haotangyuan.shortlink.vo

/**
 * 短链接浏览器监控响应参数
 *
 * @author haotangyuan
 */
data class LinkStatsBrowserVO(
    /**
     * 统计
     */
    var cnt: Int? = null,

    /**
     * 浏览器
     */
    var browser: String? = null,

    /**
     * 占比
     */
    var ratio: Double? = null,
)
