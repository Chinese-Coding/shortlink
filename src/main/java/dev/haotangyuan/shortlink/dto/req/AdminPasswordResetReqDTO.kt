package dev.haotangyuan.shortlink.dto.req

/**
 * 超管：重置用户密码请求参数
 *
 * @author haotangyuan
 */
open class AdminPasswordResetReqDTO {
    /** 新密码，规则与注册时一致 */
    open var newPassword: String? = null
}
