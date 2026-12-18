package dev.haotangyuan.shortlink.dto.req

import com.fasterxml.jackson.annotation.JsonFormat

import java.util.Date

/**
 * 短链接批量创建请求对象
 *
 * @author haotangyuan
 */
data class LinkBatchCreateReqDTO(
    /**
     * 原始链接集合
     */
    var originUrls: MutableList<String>? = null,

    /**
     * 描述集合
     */
    var describes: MutableList<String>? = null,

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
)
