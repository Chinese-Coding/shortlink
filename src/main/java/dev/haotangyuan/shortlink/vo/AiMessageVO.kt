package dev.haotangyuan.shortlink.vo

import java.util.Date

/**
 * AI 消息返回对象
 */
data class AiMessageVO(
    /**
     * 角色: user / assistant
     */
    var role: String? = null,

    /**
     * 消息文本内容
     */
    var content: String? = null,

    /**
     * 创建时间
     */
    var createTime: Date? = null,
)
