package dev.haotangyuan.shortlink.dto.req

import com.fasterxml.jackson.annotation.JsonFormat

import java.util.Date

/**
 * 创建 API 访问令牌请求
 */
data class TokenCreateReqDTO(
    /**
     * 令牌名称
     */
    var name: String? = null,

    /**
     * 描述
     */
    var describe: String? = null,

    /**
     * 有效期，null 表示永不过期
     */
    @field:JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    var validDate: Date? = null,
)
