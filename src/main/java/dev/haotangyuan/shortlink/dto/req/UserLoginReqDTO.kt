package dev.haotangyuan.shortlink.dto.req

/**
 * 用户登录请求参数
 *
 * @author haotangyuan
 */
data class UserLoginReqDTO(
    /**
     * 用户名
     */
    var username: String? = null,

    /**
     * 密码
     */
    var password: String? = null,
)
