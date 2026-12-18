package dev.haotangyuan.shortlink.dto.req

/**
 * 分页查询回收站请求参数
 *
 * @author haotangyuan
 */
data class RecycleBinLinkPageReqDTO(
    /**
     * 分组列表
     */
    var gidList: MutableList<String>? = null,
) : PageReqDTO() {
    override fun canEqual(other: Any?): Boolean = other is RecycleBinLinkPageReqDTO
}
