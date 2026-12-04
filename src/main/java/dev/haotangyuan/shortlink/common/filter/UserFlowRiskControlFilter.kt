package dev.haotangyuan.shortlink.common.filter

import com.alibaba.fastjson2.JSON
import dev.haotangyuan.shortlink.common.biz.user.UserContext
import dev.haotangyuan.shortlink.common.config.UserFlowRiskControlConfiguration
import dev.haotangyuan.shortlink.common.constant.UserConstant.Companion.PUBLIC_USERNAME
import dev.haotangyuan.shortlink.common.convention.errorcode.BaseErrorCode.FLOW_LIMIT_ERROR
import dev.haotangyuan.shortlink.common.convention.exception.ClientException
import dev.haotangyuan.shortlink.common.convention.result.Results
import jakarta.servlet.Filter
import jakarta.servlet.FilterChain
import jakarta.servlet.ServletException
import jakarta.servlet.ServletRequest
import jakarta.servlet.ServletResponse
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.core.io.ClassPathResource
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.DefaultRedisScript
import org.springframework.scripting.support.ResourceScriptSource

import java.io.IOException

/**
 * 用户操作流量风控过滤器
 *
 * @author: haotangyuan
 */
class UserFlowRiskControlFilter(
    private val stringRedisTemplate: StringRedisTemplate,
    private val userFlowRiskControlConfiguration: UserFlowRiskControlConfiguration,
) : Filter {

    @Throws(IOException::class, ServletException::class)
    override fun doFilter(request: ServletRequest, response: ServletResponse, filterChain: FilterChain) {
        val username = UserContext.getUsername()
        val method = (request as HttpServletRequest).method
        if (isReadOnly(method) || username == null || PUBLIC_USERNAME == username) {
            filterChain.doFilter(request, response)
            return
        }
        val result: Long?
        try {
            result = stringRedisTemplate.execute(
                REDIS_SCRIPT,
                listOf(username),
                userFlowRiskControlConfiguration.timeWindow.toString(),
            )
        } catch (ex: Exception) {
            log.error("执行用户请求流量限制LUA脚本出错", ex)
            tooMany(response as HttpServletResponse)
            return
        }
        if (result == null || result > userFlowRiskControlConfiguration.maxAccessCount!!) {
            tooMany(response as HttpServletResponse)
            return
        }
        filterChain.doFilter(request, response)
    }

    private fun isReadOnly(method: String?): Boolean =
        "GET".equals(method, ignoreCase = true) ||
            "HEAD".equals(method, ignoreCase = true) ||
            "OPTIONS".equals(method, ignoreCase = true)

    @Throws(IOException::class)
    private fun tooMany(resp: HttpServletResponse) {
        // 用户级限流：返回 429，携带 JSON 错误体
        resp.status = 429
        resp.characterEncoding = "UTF-8"
        resp.contentType = "application/json;charset=UTF-8"
        val body = JSON.toJSONString(Results.failure(ClientException(FLOW_LIMIT_ERROR)))
        resp.writer.use { writer ->
            writer.print(body)
        }
    }

    companion object {
        private val log = LoggerFactory.getLogger(UserFlowRiskControlFilter::class.java)

        private const val USER_FLOW_RISK_CONTROL_LUA_SCRIPT_PATH = "lua/user_flow_risk_control.lua"

        private val REDIS_SCRIPT: DefaultRedisScript<Long> = DefaultRedisScript<Long>().apply {
            setScriptSource(ResourceScriptSource(ClassPathResource(USER_FLOW_RISK_CONTROL_LUA_SCRIPT_PATH)))
            resultType = Long::class.javaObjectType
        }
    }
}
