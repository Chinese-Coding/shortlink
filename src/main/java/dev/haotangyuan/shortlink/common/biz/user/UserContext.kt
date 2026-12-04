package dev.haotangyuan.shortlink.common.biz.user

import com.alibaba.ttl.TransmittableThreadLocal
import dev.haotangyuan.shortlink.common.convention.errorcode.BaseErrorCode.USER_TOKEN_FAIL
import dev.haotangyuan.shortlink.common.convention.exception.ClientException

/** 用户上下文：仅保存 username */
open class UserContext {
    companion object {
        private val usernameHolder: ThreadLocal<String?> = TransmittableThreadLocal()

        /** 设置用户名到上下文 */
        @JvmStatic
        fun setUsername(username: String?) {
            usernameHolder.set(username)
        }

        /** 获取上下文中的用户名 */
        @JvmStatic
        fun getUsername(): String? = usernameHolder.get()

        /**
         * 获取当前登录用户名，上下文中没有用户时抛出 [ClientException]（USER_TOKEN_FAIL）。
         * 供必须登录才能访问的业务代码使用；可能处于未登录状态的代码请用 [getUsername]。
         */
        @JvmStatic
        fun requireUsername(): String =
            usernameHolder.get()?.takeIf { it.isNotBlank() } ?: throw ClientException(USER_TOKEN_FAIL)

        /** 清理上下文 */
        @JvmStatic
        fun removeUser() {
            usernameHolder.remove()
        }
    }
}
