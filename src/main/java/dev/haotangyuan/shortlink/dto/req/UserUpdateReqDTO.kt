package dev.haotangyuan.shortlink.dto.req

/**
 * @author haotangyuan
 */
data class UserUpdateReqDTO(
    /**
     * 用户名
     */
    var username: String? = null,

    /**
     * 密码
     */
    var password: String? = null,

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

    /**
     * 邮箱验证码。开启邮箱验证且修改了邮箱时必填，验证码发到新邮箱
     */
    var code: String? = null,
)
