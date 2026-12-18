package dev.haotangyuan.shortlink.dto.req

import com.fasterxml.jackson.annotation.JsonFormat

import java.util.Date

/**
 * 短链接创建请求参数
 *
 * @author haotangyuan
 */
data class LinkCreateReqDTO(
    /**
     * 域名
     */
    var domain: String? = null,

    /**
     * 原始链接
     */
    var originUrl: String? = null,

    /**
     * 分组标识
     */
    var gid: String? = null,

    /**
     * 创建类型 0：接口创建 1：控制台创建
     */
    var createdType: Int? = null,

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
