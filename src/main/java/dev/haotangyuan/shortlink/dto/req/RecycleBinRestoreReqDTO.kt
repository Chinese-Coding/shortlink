package dev.haotangyuan.shortlink.dto.req

/**
 * 回收站保存请求参数
 *
 * @author haotangyuan
 */
data class RecycleBinRestoreReqDTO(
    /**
     * 分组标识
     */
    var gid: String? = null,

    /**
     * 短链接
     */
    var fullShortUrl: String? = null,
)
