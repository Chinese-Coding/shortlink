package dev.haotangyuan.shortlink.vo

import com.fasterxml.jackson.annotation.JsonFormat

import java.util.Date

/**
 * 短链接监控访问记录响应参数
 *
 * @author haotangyuan
 */
data class LinkStatsAccessRecordVO(
    /**
     * 访客类型
     */
    var uvType: String? = null,

    /**
     * 浏览器
     */
    var browser: String? = null,

    /**
     * 操作系统
     */
    var os: String? = null,

    /**
     * ip
     */
    var ip: String? = null,

    /**
     * 访问网络
     */
    var network: String? = null,

    /**
     * 访问设备
     */
    var device: String? = null,

    /**
     * 地区
     */
    var locale: String? = null,

    /**
     * 访客标识
     */
    var visitorId: String? = null,

    /**
     * 访问时间
     */
    @field:JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    var createTime: Date? = null,
)
