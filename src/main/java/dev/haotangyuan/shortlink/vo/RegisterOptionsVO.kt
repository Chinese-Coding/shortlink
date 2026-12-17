package dev.haotangyuan.shortlink.vo

/**
 * 注册页需要的配置，前端据此决定是否显示邮箱验证码
 */
data class RegisterOptionsVO(
    /**
     * 注册是否要求邮箱验证码
     */
    val mailVerifyRequired: Boolean,
)
