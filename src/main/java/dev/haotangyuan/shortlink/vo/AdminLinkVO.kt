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
    /**
     * 所属分组是否在封禁名单里（所有者被禁用）。
     * 禁用用户不改 enableStatus，只把 gid 写进 Redis 封禁名单，所以要单独返回这个状态，
     * 否则被禁用用户的链接在列表里仍然显示为启用，实际上已经无法跳转。
     */
    open var banned: Boolean = false,
)
