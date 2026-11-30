package dev.haotangyuan.shortlink.mcp

import cn.hutool.core.date.DateUtil
import com.fasterxml.jackson.databind.ObjectMapper
import dev.haotangyuan.shortlink.common.biz.user.UserContext
import dev.haotangyuan.shortlink.common.constant.UserConstant
import dev.haotangyuan.shortlink.dto.req.LinkCreateReqDTO
import dev.haotangyuan.shortlink.service.LinkService
import io.modelcontextprotocol.json.jackson.JacksonMcpJsonMapper
import io.modelcontextprotocol.server.McpServer
import io.modelcontextprotocol.server.McpSyncServer
import io.modelcontextprotocol.server.transport.WebMvcSseServerTransportProvider
import io.modelcontextprotocol.spec.McpSchema
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.servlet.function.RouterFunction
import org.springframework.web.servlet.function.ServerResponse
import java.time.Duration
import java.util.Date

/**
 * MCP 配置（基于官方 Java SDK 标准实现）
 * - 使用 WebMvcSseServerTransportProvider 暴露标准 SSE/消息端点
 * - 通过 McpServer 同步构建并注册工具
 */
@Configuration
class ShortLinkMcpServer(private val objectMapper: ObjectMapper) {

    @Bean
    fun transportProvider(): WebMvcSseServerTransportProvider {
        log.info("Creating MCP transport provider via builder. sse={}, message={}", SSE_ENDPOINT, MESSAGE_ENDPOINT)
        return WebMvcSseServerTransportProvider.builder()
            .jsonMapper(JacksonMcpJsonMapper(objectMapper))
            .sseEndpoint(SSE_ENDPOINT)
            .messageEndpoint(MESSAGE_ENDPOINT)
            .keepAliveInterval(Duration.ofSeconds(20))
            .build()
    }

    // 将传输层 RouterFunction 注册到 Spring 容器
    @Bean
    fun mcpRouter(provider: WebMvcSseServerTransportProvider): RouterFunction<ServerResponse> =
        provider.routerFunction

    // 构建并注册 MCP 服务器与工具
    @Bean
    fun mcpServer(provider: WebMvcSseServerTransportProvider, linkService: LinkService): McpSyncServer {
        // 定义工具的输入 JSON Schema
        val properties = HashMap<String, Any>()
        properties["originUrl"] = mapOf(
            "type" to "string",
            "description" to "The original long URL to shorten"
        )
        properties["describe"] = mapOf(
            "type" to "string",
            "description" to "Optional description for the link"
        )
        val inputSchema = McpSchema.JsonSchema(
            "object",
            properties,
            listOf("originUrl"),
            false,
            null,
            null
        )

        val createShortLinkTool = McpSchema.Tool.builder()
            .name("createShortLink")
            .title("Create Short Link")
            .description("Create a short link from a long URL with 3-day validity period")
            .inputSchema(inputSchema)
            .build()

        // 仅启用 tools 能力
        val caps = McpSchema.ServerCapabilities.builder()
            .tools(true)
            .build()

        // 构建同步服务器，注册工具调用处理器
        val server = McpServer.sync(provider)
            .serverInfo("ShortLink MCP Server", "1.0.0")
            .capabilities(caps)
            .requestTimeout(Duration.ofSeconds(30))
            .toolCall(createShortLinkTool) { _, callReq ->
                val args = callReq.arguments()
                val originUrl = args?.get("originUrl") as String?
                val describe = args?.get("describe") as String?

                if (originUrl == null || originUrl.isBlank()) {
                    return@toolCall McpSchema.CallToolResult("originUrl is required", true)
                }

                try {
                    // 切换至 public 用户上下文
                    UserContext.setUsername(UserConstant.PUBLIC_USERNAME)

                    val linkRequest = LinkCreateReqDTO()
                    linkRequest.originUrl = originUrl
                    linkRequest.describe = describe
                    linkRequest.createdType = 0
                    // 默认 3 天有效
                    val validDate = DateUtil.offsetDay(Date(), 3)
                    linkRequest.validDate = validDate

                    val linkResponse = linkService.createLink(linkRequest)

                    val text = String.format(
                        "Short link created successfully!\n" +
                            "Original URL: %s\n" +
                            "Short URL: %s\n" +
                            "Description: %s\n" +
                            "Valid until: %s",
                        originUrl,
                        linkResponse.fullShortUrl,
                        describe ?: "No description",
                        DateUtil.formatDateTime(validDate)
                    )

                    McpSchema.CallToolResult(listOf(McpSchema.TextContent(text)), false)
                } catch (e: Exception) {
                    log.error("MCP: Failed to create short link", e)
                    McpSchema.CallToolResult("Failed to create short link", true)
                } finally {
                    UserContext.removeUser()
                }
            }
            .build()

        log.info("MCP server initialized with tool: createShortLink")
        return server
    }

    companion object {
        private val log = LoggerFactory.getLogger(ShortLinkMcpServer::class.java)

        private const val SSE_ENDPOINT = "/api/mcp"
        private const val MESSAGE_ENDPOINT = "/api/mcp/message"
    }
}
