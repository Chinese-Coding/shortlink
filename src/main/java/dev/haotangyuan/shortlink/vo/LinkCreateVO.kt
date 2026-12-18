package dev.haotangyuan.shortlink.vo

/**
 * 短链接创建响应参数
 *
 * @author haotangyuan
 */
data class LinkCreateVO(
    /**
     * 分组标识
     */
    var gid: String? = null,

    /**
     * 原始链接
     */
    var originUrl: String? = null,

    /**
     * 短链接
     */
    var fullShortUrl: String? = null,
)
