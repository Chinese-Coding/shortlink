package dev.haotangyuan.shortlink.dto.req

import com.fasterxml.jackson.annotation.JsonFormat

import java.util.Date

/**
 * 短链接修改请求参数
 *
 * @author haotangyuan
 */
data class LinkUpdateReqDTO(
    /**
     * 原始链接
     */
    var originUrl: String? = null,

    /**
     * 完整短链接
     */
    var fullShortUrl: String? = null,

    /**
     * 原始分组标识
     */
    var originGid: String? = null,

    /**
     * 分组标识
     */
    var gid: String? = null,

    /**
     * 有效期类型 0：永久有效 1：自定义
     */
    var validDateType: Int? = null,

    /**
     * 有效期
     */
    @field:JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    var validDate: Date? = null,

    /**
     * 描述
     */
    var describe: String? = null,
)
