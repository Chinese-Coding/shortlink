package dev.haotangyuan.shortlink.dto.req

/**
 * AI 对话请求参数
 */
data class AiChatReqDTO(
    var message: String? = null,

    var sessionId: String? = null,
)
