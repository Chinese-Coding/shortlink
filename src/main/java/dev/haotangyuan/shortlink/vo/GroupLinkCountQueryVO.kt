package dev.haotangyuan.shortlink.vo

/**
 * 分组查询响应参数
 *
 * @author haotangyuan
 */
data class GroupLinkCountQueryVO(
    /**
     * 分组标识
     */
    var gid: String? = null,

    /**
     * 短链接数
     */
    var linkCount: Int? = null,

    /**
     * 累计访问量
     */
    var totalPv: Long? = null,

    /**
     * 今日访问量
     */
    var todayPv: Long? = null,
)
