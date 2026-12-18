package dev.haotangyuan.shortlink.vo

import com.fasterxml.jackson.annotation.JsonFormat
import com.fasterxml.jackson.databind.annotation.JsonSerialize
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer

import java.util.Date

/**
 * 短链接分页响应参数
 *
 * @author haotangyuan
 */
data class LinkPageVO(
    /**
     * id
     */
    @field:JsonSerialize(using = ToStringSerializer::class)
    var id: Long? = null,

    /**
     * 域名
     */
    var domain: String? = null,

    /**
     * 短链接
     */
    var shortUri: String? = null,

    /**
     * 完整短链接
     */
    var fullShortUrl: String? = null,

    /**
     * 原始链接
     */
    var originUrl: String? = null,

    /**
     * 分组标识
     */
    var gid: String? = null,

    /**
     * 有效期类型 0：永久有效 1：自定义
     */
    var validDateType: Int? = null,

    /**
     * 有效期
     */
    @field:JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    var validDate: Date? = null,

    /**
     * 创建时间
     */
    @field:JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    var createTime: Date? = null,

    /**
     * 描述
     */
    var describe: String? = null,

    /**
     * 网站标识
     */
    var favicon: String? = null,

    /**
     * 历史PV
     */
    var totalPv: Int? = null,

    /**
     * 历史UV
     */
    var totalUv: Int? = null,

    /**
     * 历史UIP
     */
    var totalUip: Int? = null,

    /**
     * 今日PV
     */
    var todayPv: Int? = null,

    /**
     * 今日UV
     */
    var todayUv: Int? = null,

    /**
     * 今日UIP
     */
    var todayUip: Int? = null,

    /**
     * 删除时间
     */
    var delTime: Long? = null,

    /**
     * 启用状态：0 启用，1 回收站，2 管理员下架
     */
    var enableStatus: Int? = null,
)
