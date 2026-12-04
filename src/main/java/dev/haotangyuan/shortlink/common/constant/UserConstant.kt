package dev.haotangyuan.shortlink.common.constant

/**
 * 用户相关常量
 */
class UserConstant {
    companion object {
        const val PUBLIC_USERNAME: String = "public"

        const val PUBLIC_GID: String = "public"

        /** 用户状态：正常 */
        const val STATUS_NORMAL: Int = 0

        /** 用户状态：已被超管禁用，不能登录 */
        const val STATUS_DISABLED: Int = 1
    }
}
