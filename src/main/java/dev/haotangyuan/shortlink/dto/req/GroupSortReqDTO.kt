package dev.haotangyuan.shortlink.dto.req

/**
 * 短链接分组排序请求参数
 *
 * @author haotangyuan
 */
data class GroupSortReqDTO(
    /**
     * 分组名
     */
    var gid: String? = null,

    /**
     * 排序
     */
    var sortOrder: Int? = null,
)
