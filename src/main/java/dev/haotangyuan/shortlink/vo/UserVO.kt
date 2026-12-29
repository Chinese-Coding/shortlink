package dev.haotangyuan.shortlink.vo

import com.fasterxml.jackson.databind.annotation.JsonSerialize
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer
import dev.haotangyuan.shortlink.common.serialize.PhoneDesensitizationSerializer

/**
 * 用户返回参数响应
 *
 * @author haotangyuan
 */
data class UserVO(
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
    @field:JsonSerialize(using = PhoneDesensitizationSerializer::class)
    var phone: String? = null,

    /**
     * 邮箱
     */
    var mail: String? = null,

    /**
     * 角色：USER 或 SUPER_ADMIN，前端据此决定是否展示超管入口
     */
    var role: String? = null,

    /**
     * 当前角色拥有的权限码，前端按权限码而不是角色控制按钮
     */
    var permissions: List<String> = emptyList(),

    /**
     * AI 运营助手是否可用（已开启且配置了 API Key），前端据此决定是否展示入口
     */
    var aiEnabled: Boolean = false,
)
