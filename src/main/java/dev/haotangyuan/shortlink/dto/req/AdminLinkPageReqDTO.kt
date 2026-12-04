package dev.haotangyuan.shortlink.dto.req

/**
 * 超管：短链接分页查询请求参数。
 * `username` 和 `gid` 必须且只能填一个：按用户查，或者按分组查（如 public 分组里的匿名链接）。
 *
 * @author haotangyuan
 */
open class AdminLinkPageReqDTO : PageReqDTO() {
    /** 用户名：查询该用户所有分组下的短链接 */
    open var username: String? = null

    /** 分组标识：查询该分组下的短链接 */
    open var gid: String? = null
}
