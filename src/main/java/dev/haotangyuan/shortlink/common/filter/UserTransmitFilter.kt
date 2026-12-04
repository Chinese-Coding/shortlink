package dev.haotangyuan.shortlink.common.filter

import cn.hutool.core.util.StrUtil
import com.alibaba.fastjson2.JSON
import dev.haotangyuan.shortlink.common.biz.user.UserContext
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.SESSION_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.USER_GIDS_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.USER_LOGIN_KEY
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
import org.springframework.data.redis.core.types.Expiration

import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * @author: haotangyuan
 */
class UserTransmitFilter(
    private val stringRedisTemplate: StringRedisTemplate,
    private val sessionTtlMinutes: Int,
) : Filter {

    private val ignoreUri: Set<String> = setOf(
        "/api/short-link/admin/v1/user/login",
        "/api/short-link/admin/v1/user/exists",
        "/api/short-link/admin/v1/user/register",
    )

    @Throws(IOException::class, ServletException::class)
    override fun doFilter(servletRequest: ServletRequest, servletResponse: ServletResponse, filterChain: FilterChain) {
        val httpServletRequest = servletRequest as HttpServletRequest
        val requestURI = httpServletRequest.requestURI
        if (!ignoreUri.contains(requestURI)) {
            val method = httpServletRequest.method
            val isRegister = requestURI == "/api/short-link/admin/v1/user" && method == "POST"
            val isLogout = requestURI == "/api/short-link/admin/v1/user/logout" && method == "DELETE"
            if (!isRegister && !isLogout) {
                val authz: String? = httpServletRequest.getHeader("Authorization")
                val adminCreate = isAdminCreate(httpServletRequest)
                // 特殊放行：admin 创建短链允许未携带 Authorization，以 public 身份创建
                if (adminCreate && StrUtil.isBlank(authz)) {
                    UserContext.setUsername(PUBLIC_USERNAME)
                } else {
                    if (StrUtil.isBlank(authz) || !StrUtil.startWithIgnoreCase(authz, "Bearer ")) {
                        unauthorized(servletResponse as HttpServletResponse)
                        return
                    }
                    val token = StrUtil.trim(authz!!.substring(7))
                    if (StrUtil.isBlank(token)) {
                        unauthorized(servletResponse as HttpServletResponse)
                        return
                    }
                    val username: String?
                    try {
                        val key = String.format(SESSION_KEY, token)
                        username = stringRedisTemplate.opsForValue().get(key)
                        if (StrUtil.isBlank(username)) {
                            unauthorized(servletResponse as HttpServletResponse)
                            return
                        }
                        // 仅会话续期，不对 gid 索引续期
                        stringRedisTemplate.expire(key, Expiration.from(sessionTtlMinutes.toLong(), TimeUnit.MINUTES))
                        expireLoginTokenIndexTTL(username!!)
                        // 仅刷新该用户 GID 正向索引集合 TTL（不回库、不补全）
                        expireUserGidsTTL(username)
                    } catch (ex: Exception) {
                        log.error("Admin session validate error", ex)
                        unauthorized(servletResponse as HttpServletResponse)
                        return
                    }
                    // 仅设置 username 即可
                    UserContext.setUsername(username)
                }
            }
        }

        try {
            filterChain.doFilter(servletRequest, servletResponse)
        } finally {
            UserContext.removeUser()
        }
    }

    private fun expireUserGidsTTL(username: String) {
        val setKey = String.format(USER_GIDS_KEY, username)
        try {
            stringRedisTemplate.expire(setKey, Expiration.from(sessionTtlMinutes.toLong(), TimeUnit.MINUTES))
        } catch (ex: Exception) {
            log.error("Expire user_gids TTL error, username={}", username, ex)
        }
    }

    private fun expireLoginTokenIndexTTL(username: String) {
        try {
            stringRedisTemplate.expire(USER_LOGIN_KEY + username, Expiration.from(sessionTtlMinutes.toLong(), TimeUnit.MINUTES))
        } catch (ex: Exception) {
            log.error("Expire login token index TTL error, username={}", username, ex)
        }
    }

    @Throws(IOException::class)
    private fun unauthorized(resp: HttpServletResponse) {
        resp.status = 401
        resp.setHeader("WWW-Authenticate", "Bearer")
        resp.contentType = "application/json;charset=UTF-8"
        val body: Any = JSON.toJSONString(Results.failure(ClientException(USER_TOKEN_FAIL)))
        resp.writer.print(body)
    }

    private fun isAdminCreate(req: HttpServletRequest): Boolean =
        "POST".equals(req.method, ignoreCase = true) && "/api/short-link/admin/v1/create" == req.requestURI

    companion object {
        private val log = LoggerFactory.getLogger(UserTransmitFilter::class.java)
    }
}
