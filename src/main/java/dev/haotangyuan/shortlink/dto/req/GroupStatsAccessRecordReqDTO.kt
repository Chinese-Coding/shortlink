package dev.haotangyuan.shortlink.dto.req

/**
 * 分组短链接监控访问记录请求参数
 *
 * @author haotangyuan
 */
data class GroupStatsAccessRecordReqDTO(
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
) : PageReqDTO() {
    override fun canEqual(other: Any?): Boolean = other is GroupStatsAccessRecordReqDTO
}
