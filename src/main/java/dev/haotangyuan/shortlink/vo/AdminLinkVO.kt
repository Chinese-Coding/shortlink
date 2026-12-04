package dev.haotangyuan.shortlink.vo

import java.util.Date

/**
 * 超管：短链接列表返回对象
 *
 * @author haotangyuan
 */
open class AdminLinkVO(
    open var gid: String? = null,
    open var fullShortUrl: String? = null,
    open var originUrl: String? = null,
    open var describe: String? = null,
    /** 0 启用，1 在回收站，2 已被管理员下架 */
    open var enableStatus: Int? = null,
    open var validDate: Date? = null,
    open var createTime: Date? = null,
)
