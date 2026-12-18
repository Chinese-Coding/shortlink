package dev.haotangyuan.shortlink.dto.req

/**
 * 短链接访问记录请求参数
 *
 * @author haotangyuan
 */
data class LinkStatsAccessRecordReqDTO(
    /**
     * 完整短链接
     */
    var fullShortUrl: String? = null,

    /**
     * 分组标识
     */
    var gid: String? = null,

    /**
     * 开始日期
     */
    var startDate: String? = null,

    /**
     * 结束日期
     */
    var endDate: String? = null,

    /**
     * 启用标识 0：启用 1：未启用
     */
    var enableStatus: Int? = null,
) : PageReqDTO() {
    override fun canEqual(other: Any?): Boolean = other is LinkStatsAccessRecordReqDTO
}
