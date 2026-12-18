package dev.haotangyuan.shortlink.vo

import java.util.Date

/**
 * AI 会话列表返回对象
 */
data class AiSessionVO(
    /**
     * 会话 UUID
     */
    var sessionId: String? = null,

    /**
     * 会话标题
     */
    var title: String? = null,

    /**
     * 创建时间
     */
    var createTime: Date? = null,

    /**
     * 更新时间（最后一条消息时间）
     */
    var updateTime: Date? = null,
)
