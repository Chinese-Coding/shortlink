package dev.haotangyuan.shortlink.common.filter

import cn.hutool.core.util.StrUtil
import com.alibaba.fastjson2.JSON
import dev.haotangyuan.shortlink.common.biz.user.UserContext
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.API_TOKEN_HASH_KEY
import dev.haotangyuan.shortlink.common.constant.UserConstant.Companion.PUBLIC_USERNAME
import dev.haotangyuan.shortlink.common.convention.errorcode.BaseErrorCode.USER_TOKEN_FAIL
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
import org.springframework.data.redis.core.StringRedisTemplate

import java.io.IOException
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * Core API Token 鉴权过滤器：拦截 /api/short-link/v1/ 下的接口
 * 校验 Authorization: Bearer {token}，通过 TokenService 解析 username
 * 仅设置 UserContext 的 username 字段
 *
 * @author: haotangyuan
 */
class ApiTokenAuthFilter(private val stringRedisTemplate: StringRedisTemplate) : Filter {

    @Throws(IOException::class, ServletException::class)
    override fun doFilter(request: ServletRequest, response: ServletResponse, chain: FilterChain) {
        val req = request as HttpServletRequest
        val resp = response as HttpServletResponse
        // 解析 Authorization: Bearer {token}
        val authz: String? = req.getHeader("Authorization")
        val hasAuthz = StrUtil.isNotBlank(authz)
        val bearer = hasAuthz && StrUtil.startWithIgnoreCase(authz, "Bearer ")

        // 仅对创建接口放行未携带 Authorization 的请求，并将其标记为 public 用户
        if (!hasAuthz && isCreatePath(req)) {
            try {
                UserContext.setUsername(PUBLIC_USERNAME)
                chain.doFilter(request, response)
            } finally {
                UserContext.removeUser()
            }
            return
        }

        // 其它情况必须是 Bearer，并且可解析到有效用户名
        if (!bearer) {
            unauthorized(resp)
            return
        }
        val token = StrUtil.trim(authz!!.substring(7))
        if (StrUtil.isBlank(token)) {
            unauthorized(resp)
            return
        }
        var username: String? = null
        try {
            val tokenHash = sha256Hex(token)
            val key = String.format(API_TOKEN_HASH_KEY, tokenHash)
            username = stringRedisTemplate.opsForValue().get(key)
        } catch (ex: Exception) {
            log.error("Read api token mapping error", ex)
        }
        if (StrUtil.isBlank(username)) {
            unauthorized(resp)
            return
        }
        try {
            UserContext.setUsername(username)
            chain.doFilter(request, response)
        } finally {
            UserContext.removeUser()
        }
    }

    private fun sha256Hex(s: String): String {
        try {
            val md = MessageDigest.getInstance("SHA-256")
            val bytes = md.digest(s.toByteArray(StandardCharsets.UTF_8))
            val sb = StringBuilder(bytes.size * 2)
            for (b in bytes) sb.append(String.format("%02x", b))
            return sb.toString()
        } catch (e: Exception) {
            throw ClientException(USER_TOKEN_FAIL)
        }
    }

    private fun isCreatePath(req: HttpServletRequest): Boolean =
        "POST".equals(req.method, ignoreCase = true) && "/api/short-link/v1/create" == req.requestURI

    @Throws(IOException::class)
    private fun unauthorized(resp: HttpServletResponse) {
        resp.status = 401
        resp.setHeader("WWW-Authenticate", "Bearer")
        resp.contentType = "application/json;charset=UTF-8"
        val body: Any = JSON.toJSONString(Results.failure(ClientException(USER_TOKEN_FAIL)))
        resp.writer.print(body)
    }

    companion object {
        private val log = LoggerFactory.getLogger(ApiTokenAuthFilter::class.java)
    }
}
