package dev.haotangyuan.shortlink.dto.req

/**
 * 超管：下架或撤销下架短链接请求参数
 *
 * @author haotangyuan
 */
open class AdminLinkTakedownReqDTO {
    /** 完整短链接 */
    open var fullShortUrl: String? = null

    /** 操作原因，写入审计日志，可为空 */
    open var reason: String? = null
}
