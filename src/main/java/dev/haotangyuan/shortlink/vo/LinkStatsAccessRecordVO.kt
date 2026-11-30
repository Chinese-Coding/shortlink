package dev.haotangyuan.shortlink.vo

import com.fasterxml.jackson.annotation.JsonFormat

import java.util.Date

/**
 * 短链接监控访问记录响应参数
 *
 * @author haotangyuan
 */
open class LinkStatsAccessRecordVO(
    /**
     * 访客类型
     */
    open var uvType: String? = null,

    /**
     * 浏览器
     */
    open var browser: String? = null,

    /**
     * 操作系统
     */
    open var os: String? = null,

    /**
     * ip
     */
    open var ip: String? = null,

    /**
     * 访问网络
     */
    open var network: String? = null,

    /**
     * 访问设备
     */
    open var device: String? = null,

    /**
     * 地区
     */
    open var locale: String? = null,

    /**
     * 访客标识
     */
    open var visitorId: String? = null,

    /**
     * 访问时间
     */
    @field:JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    open var createTime: Date? = null,
) {

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LinkStatsAccessRecordVO || !other.canEqual(this)) return false
        return uvType == other.uvType &&
            browser == other.browser &&
            os == other.os &&
            ip == other.ip &&
            network == other.network &&
            device == other.device &&
            locale == other.locale &&
            visitorId == other.visitorId &&
            createTime == other.createTime
    }

    protected open fun canEqual(other: Any?): Boolean = other is LinkStatsAccessRecordVO

    override fun hashCode(): Int {
        var result = 1
        result = result * 59 + (uvType?.hashCode() ?: 43)
        result = result * 59 + (browser?.hashCode() ?: 43)
        result = result * 59 + (os?.hashCode() ?: 43)
        result = result * 59 + (ip?.hashCode() ?: 43)
        result = result * 59 + (network?.hashCode() ?: 43)
        result = result * 59 + (device?.hashCode() ?: 43)
        result = result * 59 + (locale?.hashCode() ?: 43)
        result = result * 59 + (visitorId?.hashCode() ?: 43)
        result = result * 59 + (createTime?.hashCode() ?: 43)
        return result
    }

    override fun toString(): String =
        "LinkStatsAccessRecordVO(uvType=$uvType, browser=$browser, os=$os, ip=$ip, network=$network, " +
            "device=$device, locale=$locale, visitorId=$visitorId, createTime=$createTime)"
}
