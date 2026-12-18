package dev.haotangyuan.shortlink.dto.req

/**
 * 分组短链接监控请求参数
 *
 * @author haotangyuan
 */
data class GroupStatsReqDTO(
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
)
