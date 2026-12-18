package dev.haotangyuan.shortlink.dao.entity

import com.baomidou.mybatisplus.annotation.TableName
import dev.haotangyuan.shortlink.common.database.BaseDO

/**
 * AI 对话消息持久层实体
 */
@TableName("t_ai_message")
data class AiMessageDO(
    /**
     * id
     */
    var id: Long? = null,

    /**
     * 所属会话 UUID
     */
    var sessionId: String? = null,

    /**
     * 角色: user / assistant
     */
    var role: String? = null,

    /**
     * 消息文本内容
     */
    var content: String? = null,
) : BaseDO() {
    override fun canEqual(other: Any?): Boolean = other is AiMessageDO
}
