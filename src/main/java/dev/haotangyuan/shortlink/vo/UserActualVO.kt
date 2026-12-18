package dev.haotangyuan.shortlink.vo

import com.fasterxml.jackson.databind.annotation.JsonSerialize
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer

/**
 * 用户返回参数响应
 *
 * @author haotangyuan
 */
data class UserActualVO(
    /**
     * ID
     */
    @field:JsonSerialize(using = ToStringSerializer::class)
    var id: Long? = null,

    /**
     * 用户名
     */
    var username: String? = null,

    /**
     * 真实姓名
     */
    var realName: String? = null,

    /**
     * 手机号
     */
    var phone: String? = null,

    /**
     * 邮箱
     */
    var mail: String? = null,
)
