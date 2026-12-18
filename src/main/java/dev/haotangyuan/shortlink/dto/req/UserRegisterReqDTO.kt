package dev.haotangyuan.shortlink.dto.req

/**
 * 用户注册请求参数
 *
 * @author haotangyuan
 */
data class UserRegisterReqDTO(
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
     * 邮箱验证码，开启注册邮箱验证时必填
     */
    var code: String? = null,
)
