package dev.haotangyuan.shortlink.controller.admin

import com.fasterxml.jackson.databind.ObjectMapper
import dev.haotangyuan.shortlink.ai.AiQuotaService
import dev.haotangyuan.shortlink.common.biz.user.UserContext
import dev.haotangyuan.shortlink.common.convention.exception.ClientException
import dev.haotangyuan.shortlink.common.convention.result.Result
import dev.haotangyuan.shortlink.common.convention.result.Results
import dev.haotangyuan.shortlink.dto.req.AiChatReqDTO
import dev.haotangyuan.shortlink.service.AiSessionService
import dev.haotangyuan.shortlink.vo.AiMessageVO
import dev.haotangyuan.shortlink.vo.AiSessionVO
import io.agentscope.core.ReActAgent
import io.agentscope.core.agent.RuntimeContext
import io.agentscope.core.event.AgentEventType
import io.agentscope.core.event.TextBlockDeltaEvent
import io.agentscope.core.event.ToolCallStartEvent
import io.agentscope.core.message.Msg
import io.agentscope.core.message.MsgRole
import io.agentscope.core.message.UserMessage
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.*
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.io.IOException
import java.util.UUID

/**
 * AI Copilot 对话接口
 * <p>
 * 提供 SSE 流式输出端点，将 AgentScope ReActAgent 的 streamEvents 事件流
 * 桥接到 Spring MVC 的 SseEmitter，实现前端实时展示 AI 分析和工具调用状态。
 * <p>
 * 支持多会话管理和多轮对话上下文：
 * - 每个会话通过 sessionId 标识（前端生成 UUID）
 * - 对话历史持久化到数据库，切换会话时可恢复
 * - 每次请求加载最近 20 条历史消息作为 LLM 上下文
 *
 * @author: haotangyuan
 */
@RestController
@ConditionalOnProperty(prefix = "short-link.ai", name = ["enabled"], havingValue = "true")
class AiChatController(
    private val analyticsAgentProvider: ObjectProvider<ReActAgent>,
    private val aiSessionService: AiSessionService,
    private val objectMapper: ObjectMapper,
    private val aiQuotaService: AiQuotaService,
) {

    /**
     * SSE 流式对话端点
     * <p>
     * 事件类型：
     * - event: session_id → 会话 ID 确认
     * - event: text       → AI 正在输出的文字片段
     * - event: tool_call  → AI 正在调用某个工具（工具名称）
     * - event: done       → 对话完成
     * - event: error      → 发生错误
     */
    @PostMapping(
        value = ["/api/short-link/admin/v1/ai/chat/stream"],
        produces = [MediaType.TEXT_EVENT_STREAM_VALUE],
    )
    fun streamChat(@RequestBody request: AiChatReqDTO): SseEmitter {
        val message = request.message
        if (message.isNullOrBlank()) {
            throw ClientException("消息不能为空")
        }
        if (message.length > MAX_MESSAGE_LENGTH) {
            throw ClientException("消息长度不能超过 $MAX_MESSAGE_LENGTH 个字符")
        }
        val requestedSessionId = request.sessionId
        val sessionId = if (requestedSessionId.isNullOrBlank()) UUID.randomUUID().toString() else requestedSessionId
        if (sessionId.length > MAX_SESSION_ID_LENGTH) {
            throw ClientException("会话标识格式不正确")
        }

        val emitter = SseEmitter(120_000L) // 2 分钟超时

        log.info("AI Chat 请求: sessionId={}, messageLength={}", sessionId, message.length)

        val analyticsAgent = analyticsAgentProvider.getIfAvailable()
        if (analyticsAgent == null) {
            try {
                emitter.send(
                    SseEmitter.event().name("error")
                        .data(objectMapper.writeValueAsString("AI 功能未配置"))
                )
                emitter.complete()
            } catch (e: IOException) {
                emitter.completeWithError(e)
            }
            return emitter
        }

        val username = UserContext.getUsername()
        if (username == null) {
            try {
                emitter.send(
                    SseEmitter.event().name("error")
                        .data(objectMapper.writeValueAsString("用户未登录"))
                )
                emitter.complete()
            } catch (ignored: IOException) {
            }
            return emitter
        }

        // 额度检查放在创建会话和保存消息之前，超额请求不落库。
        // 用 SSE error 事件返回：普通异常响应是 200 的 JSON，前端按事件流解析会静默丢掉提示
        if (!aiQuotaService.tryAcquire(username)) {
            try {
                emitter.send(
                    SseEmitter.event().name("error")
                        .data(objectMapper.writeValueAsString("今日 AI 对话次数已达上限（${aiQuotaService.dailyLimit} 次），请明天再试"))
                )
                emitter.complete()
            } catch (e: IOException) {
                emitter.completeWithError(e)
            }
            return emitter
        }

        // 1. 幂等创建会话
        aiSessionService.getOrCreateSession(sessionId)

        // 2. 检查是否为首条消息（用于后续更新标题）
        val msgCountBefore = aiSessionService.getMessageCount(sessionId)

        // 3. 保存用户消息
        aiSessionService.saveMessage(sessionId, "user", message)

        // 4. 加载历史消息，构建 LLM 上下文
        val history = aiSessionService.getSessionMessages(sessionId)
        val conversation = buildConversation(history)

        // 5. 发送 session_id 确认事件
        val finalSessionId = sessionId
        try {
            emitter.send(
                SseEmitter.event().name("session_id")
                    .data(objectMapper.writeValueAsString(finalSessionId))
            )
        } catch (e: IOException) {
            emitter.completeWithError(e)
            return emitter
        }

        // 6. 流式调用 Agent（带完整对话历史）
        val assistantText = StringBuilder()
        val runtimeContext = RuntimeContext.builder()
            .userId(username)
            .sessionId(sessionId)
            .build()
        val subscription = analyticsAgent.streamEvents(conversation, runtimeContext)
            .subscribe(
                { event ->
                    try {
                        if (event.type == AgentEventType.TEXT_BLOCK_DELTA) {
                            val delta = (event as TextBlockDeltaEvent).delta
                            assistantText.append(delta)
                            // JSON 编码 delta，将 \n 转义为 \\n，防止 SSE 协议将换行误解为事件边界
                            emitter.send(
                                SseEmitter.event()
                                    .name("text")
                                    .data(objectMapper.writeValueAsString(delta))
                            )
                        } else if (event.type == AgentEventType.TOOL_CALL_START) {
                            val toolName = (event as ToolCallStartEvent).toolCallName
                            emitter.send(
                                SseEmitter.event()
                                    .name("tool_call")
                                    .data(objectMapper.writeValueAsString(toolName))
                            )
                        }
                    } catch (e: IOException) {
                        emitter.completeWithError(e)
                    }
                },
                { error ->
                    log.error("AI Chat 流式输出异常", error)
                    try {
                        emitter.send(
                            SseEmitter.event()
                                .name("error")
                                .data(objectMapper.writeValueAsString("AI 处理出错，请稍后重试"))
                        )
                    } catch (ignored: IOException) {
                    }
                    emitter.completeWithError(error)
                },
                {
                    // 保存 assistant 回复
                    val fullText = assistantText.toString()
                    if (fullText.isNotBlank()) {
                        try {
                            aiSessionService.saveMessage(finalSessionId, "assistant", fullText)
                        } catch (e: Exception) {
                            log.error("保存 AI 回复失败", e)
                        }
                    }

                    // 如果是首条消息，更新会话标题
                    if (msgCountBefore == 0L) {
                        val title = if (message.length > 30) message.substring(0, 30) + "..." else message
                        try {
                            aiSessionService.updateSessionTitle(finalSessionId, title)
                        } catch (e: Exception) {
                            log.error("更新会话标题失败", e)
                        }
                    }

                    try {
                        emitter.send(
                            SseEmitter.event()
                                .name("done")
                                .data(objectMapper.writeValueAsString("[DONE]"))
                        )
                    } catch (ignored: IOException) {
                    }
                    emitter.complete()
                    log.info("AI Chat 完成: sessionId={}", finalSessionId)
                },
            )
        emitter.onCompletion { subscription.dispose() }
        emitter.onError { subscription.dispose() }
        emitter.onTimeout {
            subscription.dispose()
            emitter.complete()
        }

        return emitter
    }

    /**
     * 获取当前用户的会话列表
     */
    @GetMapping("/api/short-link/admin/v1/ai/sessions")
    fun listSessions(): Result<List<AiSessionVO>> =
        Results.success(aiSessionService.listSessions())

    /**
     * 获取指定会话的消息列表
     */
    @GetMapping("/api/short-link/admin/v1/ai/sessions/{sessionId}/messages")
    fun getSessionMessages(@PathVariable sessionId: String): Result<List<AiMessageVO>> =
        Results.success(aiSessionService.getSessionMessages(sessionId))

    /**
     * 删除会话及其消息
     */
    @DeleteMapping("/api/short-link/admin/v1/ai/sessions/{sessionId}")
    fun deleteSession(@PathVariable sessionId: String): Result<Void> {
        aiSessionService.deleteSession(sessionId)
        return Results.success()
    }

    /**
     * 从数据库消息记录构建 LLM 对话上下文
     * <p>
     * 取最近 MAX_HISTORY_MESSAGES 条消息，转换为 AgentScope Msg 列表
     */
    private fun buildConversation(history: List<AiMessageVO>): List<Msg> {
        val conversation = ArrayList<Msg>()

        // 只取最近 N 条消息
        val start = maxOf(0, history.size - MAX_HISTORY_MESSAGES)
        for (i in start until history.size) {
            val msg = history[i]
            if ("user" == msg.role) {
                conversation.add(UserMessage(msg.content))
            } else if ("assistant" == msg.role) {
                conversation.add(
                    Msg.builder()
                        .role(MsgRole.ASSISTANT)
                        .textContent(msg.content)
                        .build()
                )
            }
        }
        return conversation
    }

    companion object {
        private val log = LoggerFactory.getLogger(AiChatController::class.java)

        /** 每次发送给 LLM 的最大历史消息数 */
        private const val MAX_HISTORY_MESSAGES = 20
        private const val MAX_MESSAGE_LENGTH = 4000
        private const val MAX_SESSION_ID_LENGTH = 36
    }
}
