package dev.haotangyuan.shortlink.dto.biz

import java.util.Date

/**
 * 短链接统计实体
 *
 * @author haotangyuan
 */
data class LinkStatsRecordDTO(
    /**
     * 完整短链接
     */
    var fullShortUrl: String? = null,

    /**
     * 访问用户IP
     */
    var uip: String? = null,

    /**
     * 操作系统
     */
    var os: String? = null,

    /**
     * 浏览器
     */
    var browser: String? = null,

    /**
     * 操作设备
     */
    var device: String? = null,

    /**
     * 访客标识，取自浏览器 visitorId Cookie 中的 UUID
     */
    var visitorId: String? = null,

    /**
     * 访问时间
     */
    var accessTime: Date? = null,
)
