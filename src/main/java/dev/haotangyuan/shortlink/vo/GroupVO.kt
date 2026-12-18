package dev.haotangyuan.shortlink.vo

/**
 * 短链接分组返回实体
 *
 * @author haotangyuan
 */
data class GroupVO(
    /**
     * 分组标识
     */
    var gid: String? = null,

    /**
     * 分组名称
     */
    var name: String? = null,

    /**
     * 分组排序
     */
    var sortOrder: Int? = null,

    /**
     * 分组下短链接数量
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
