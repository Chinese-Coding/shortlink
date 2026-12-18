package dev.haotangyuan.shortlink.dto.req

/**
 * 短链接分页请求参数
 *
 * @author haotangyuan
 */
data class LinkPageReqDTO(
    /**
     * 分组标识
     */
    var gid: String? = null,

    /**
     * 搜索关键词
     */
    var keyword: String? = null,

    /**
     * 排序标识
     */
    var orderTag: String? = null,
) : PageReqDTO() {
    override fun canEqual(other: Any?): Boolean = other is LinkPageReqDTO
}
