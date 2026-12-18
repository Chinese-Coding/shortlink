package dev.haotangyuan.shortlink.vo

/**
 * 短链接基础信息响应参数
 *
 * @author haotangyuan
 */
data class LinkBaseInfoVO(
    /**
     * 描述信息
     */
    var describe: String? = null,

    /**
     * 原始链接
     */
    var originUrl: String? = null,

    /**
     * 短链接
     */
    var fullShortUrl: String? = null,
)
