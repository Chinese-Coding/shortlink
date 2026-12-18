package dev.haotangyuan.shortlink.dto.req

/**
 * 短链接分组修改请求参数
 *
 * @author haotangyuan
 */
data class GroupUpdateReqDTO(
    /**
     * 分组标识
     */
    var gid: String? = null,

    /**
     * 分组名
     */
    var name: String? = null,
)
