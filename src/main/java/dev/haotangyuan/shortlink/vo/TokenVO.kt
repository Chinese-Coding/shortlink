package dev.haotangyuan.shortlink.vo

import com.fasterxml.jackson.databind.annotation.JsonSerialize
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer

import java.util.Date

/**
 * API 访问令牌返回对象（列表）
 */
data class TokenVO(
    /**
     * 令牌 ID
     */
    @field:JsonSerialize(using = ToStringSerializer::class)
    var id: Long? = null,

    /**
     * token 脱敏
     */
    var tokenMasked: String? = null,

    /**
     * 令牌名称
     */
    var name: String? = null,

    /**
     * 启用标识 0：启用 1：未启用
     */
    var enableStatus: Int? = null,

    /**
     * 有效期（时间戳，单位毫秒），null 表示永不过期
     */
    var validDate: Date? = null,

    /**
     * 描述
     */
    var describe: String? = null,

    /**
     * 修改时间
     */
    var updateTime: Date? = null,
)
