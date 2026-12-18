package dev.haotangyuan.shortlink.dao.entity

import com.baomidou.mybatisplus.annotation.TableName
import dev.haotangyuan.shortlink.common.database.BaseDO

/**
 * AI 对话会话持久层实体
 */
@TableName("t_ai_session")
data class AiSessionDO(
    /**
     * id
     */
    var id: Long? = null,

    /**
     * UUID 会话标识（前端生成）
     */
    var sessionId: String? = null,

    /**
     * 所属用户名
     */
    var username: String? = null,

    /**
     * 会话标题（首条用户消息截断 30 字）
     */
    var title: String? = null,
) : BaseDO() {
    override fun canEqual(other: Any?): Boolean = other is AiSessionDO
}
