package dev.haotangyuan.shortlink.dto.req

/**
 * 超管：用户分页查询请求参数
 *
 * @author haotangyuan
 */
open class AdminUserPageReqDTO : PageReqDTO() {
    /** 用户名关键词，模糊匹配；为空则查询全部 */
    open var keyword: String? = null
}
