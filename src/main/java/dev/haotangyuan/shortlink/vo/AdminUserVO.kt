package dev.haotangyuan.shortlink.vo

import com.fasterxml.jackson.databind.annotation.JsonSerialize
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer

import java.util.Date

/**
 * 超管：用户列表返回对象。不包含手机号、邮箱和密码。
 *
 * @author haotangyuan
 */
open class AdminUserVO(
    @field:JsonSerialize(using = ToStringSerializer::class)
    open var id: Long? = null,
    open var username: String? = null,
    open var realName: String? = null,
    /** 角色：USER 或 SUPER_ADMIN */
    open var role: String? = null,
    /** 账号状态：0 正常，1 已禁用 */
    open var status: Int? = null,
    open var createTime: Date? = null,
)
