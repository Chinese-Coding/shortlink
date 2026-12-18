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
 * 管理端（路径以 `/api/short-link/admin/` 开头）登录鉴权过滤器
 *
 * 做三件事：
 * 1. 校验：从 `Authorization: Bearer <token>` 取出 token，到 Redis 查会话，查不到返回 401。
 * 2. 传递：校验通过后，把用户名放进 [UserContext]（ThreadLocal），后面的 Controller 和 Service 直接读取。
 * 3. 续期：每次校验通过都刷新会话的 TTL（滑动过期），用户持续操作就不会掉线。
 *
 * 请求结束时一定会清理 [UserContext]，避免线程池复用线程后串用户。
 * 注册位置和顺序见 UserConfiguration（order = 0，最先执行）。
 *
 * @author: haotangyuan
 */
class UserTransmitFilter(
    private val stringRedisTemplate: StringRedisTemplate,
    private val sessionTtlMinutes: Int,
) : Filter {

    // 不需要登录的接口：登录、检查用户名是否存在、注册、注册配置、发送注册邮箱验证码。
    // 这些请求直接放行，不会设置 UserContext
    private val ignoreUri: Set<String> = setOf(
        "/api/short-link/admin/v1/user/login",
        "/api/short-link/admin/v1/user/exists",
        "/api/short-link/admin/v1/user/register",
        "/api/short-link/admin/v1/user/register-options",
        "/api/short-link/admin/v1/user/mail-code",
    )

    @Throws(IOException::class, ServletException::class)
    override fun doFilter(servletRequest: ServletRequest, servletResponse: ServletResponse, filterChain: FilterChain) {
        val httpServletRequest = servletRequest as HttpServletRequest
        val requestURI = httpServletRequest.requestURI

        // 第一步：白名单路径整体跳过鉴权，直接走到最下面的 filterChain.doFilter
        if (!ignoreUri.contains(requestURI)) {
            val method = httpServletRequest.method
            // 注册（POST /user）和退出登录（DELETE /user/logout）也不走校验，
            // 它们要按“请求方法 + 路径”一起判断，所以没放进上面只看路径的 ignoreUri
            val isRegister = requestURI == "/api/short-link/admin/v1/user" && method == "POST"
            val isLogout = requestURI == "/api/short-link/admin/v1/user/logout" && method == "DELETE"

            if (!isRegister && !isLogout) {
                // 第二步：取请求头，格式应为 `Authorization: Bearer <token>`
                val authz: String? = httpServletRequest.getHeader("Authorization")
                val adminCreate = isAdminCreate(httpServletRequest)
                // todo: 其实就是以匿名身份创建的, 但是叫 admin 是否合适呢? 是不是应该改叫其他名字呢?
                // 特殊放行：admin 创建短链允许未携带 Authorization，以 public 身份创建。
                // 只有“没带请求头”才放行；带了请求头就走下面的正常校验，token 无效照样返回 401
                if (adminCreate && StrUtil.isBlank(authz)) {
                    UserContext.setUsername(PUBLIC_USERNAME)
                } else {
                    // 第三步：请求头必须存在，且以 `Bearer ` 开头（不区分大小写），否则 401
                    if (StrUtil.isBlank(authz) || !StrUtil.startWithIgnoreCase(authz, "Bearer ")) {
                        unauthorized(servletResponse as HttpServletResponse)
                        return
                    }
                    // "Bearer " 一共 7 个字符，截掉前缀后就是 token 本体
                    val token = StrUtil.trim(authz!!.substring(7))
                    if (StrUtil.isBlank(token)) {
                        unauthorized(servletResponse as HttpServletResponse)
                        return
                    }
                    val username: String?
                    try {
                        // 第四步：用 token 到 Redis 查会话，登录时写入的是 token -> 用户名
                        val key = String.format(SESSION_KEY, token)
                        username = stringRedisTemplate.opsForValue().get(key)
                        // 查不到说明 token 不存在或会话已过期，视为未登录
                        if (StrUtil.isBlank(username)) {
                            unauthorized(servletResponse as HttpServletResponse)
                            return
                        }
                        // 第五步：校验通过，给三个相关的 Redis 键续期（滑动过期）
                        // 5.1 会话本身
                        stringRedisTemplate.expire(key, Expiration.from(sessionTtlMinutes.toLong(), TimeUnit.MINUTES))
                        // 5.2 用户名 -> token 的反向索引
                        expireLoginTokenIndexTTL(username!!)
                        // 5.3 用户的 GID 集合（不回库、不补全，只刷新 TTL）
                        expireUserGidsTTL(username)
                    } catch (ex: Exception) {
                        // Redis 异常等任何错误都按未登录处理（宁可拒绝，也不放行）
                        log.error("Admin session validate error", ex)
                        unauthorized(servletResponse as HttpServletResponse)
                        return
                    }
                    // 第六步：把用户名放进 ThreadLocal，后面的代码用 UserContext.getUsername() 读取
                    UserContext.setUsername(username)
                }
            }
        }

        // 第七步：放行到后面的过滤器和 Controller。
        // finally 保证无论是否抛异常都清理 ThreadLocal，避免线程复用后残留上一个用户。
        // 上面 401 提前 return 的请求没设置过用户名，不需要清理
        try {
            filterChain.doFilter(servletRequest, servletResponse)
        } finally {
            UserContext.removeUser()
        }
    }

    /** 刷新用户 GID 集合的 TTL。失败只记录日志，不影响本次请求 */
    private fun expireUserGidsTTL(username: String) {
        val setKey = String.format(USER_GIDS_KEY, username)
        try {
            stringRedisTemplate.expire(setKey, Expiration.from(sessionTtlMinutes.toLong(), TimeUnit.MINUTES))
        } catch (ex: Exception) {
            log.error("Expire user_gids TTL error, username={}", username, ex)
        }
    }

    /** 刷新“用户名 -> token”反向索引的 TTL。失败只记录日志，不影响本次请求 */
    private fun expireLoginTokenIndexTTL(username: String) {
        try {
            stringRedisTemplate.expire(USER_LOGIN_KEY + username, Expiration.from(sessionTtlMinutes.toLong(), TimeUnit.MINUTES))
        } catch (ex: Exception) {
            log.error("Expire login token index TTL error, username={}", username, ex)
        }
    }

    /** 返回 401 和统一的 JSON 错误体，`WWW-Authenticate: Bearer` 告诉客户端应使用 Bearer 令牌 */
    @Throws(IOException::class)
    private fun unauthorized(resp: HttpServletResponse) {
        resp.status = 401
        resp.setHeader("WWW-Authenticate", "Bearer")
        resp.contentType = "application/json;charset=UTF-8"
        val body: Any = JSON.toJSONString(Results.failure(ClientException(USER_TOKEN_FAIL)))
        resp.writer.print(body)
    }

    /** 是否为管理端创建短链请求（POST /admin/v1/create），只有它允许不登录以 public 身份使用 */
    private fun isAdminCreate(req: HttpServletRequest): Boolean =
        "POST".equals(req.method, ignoreCase = true) && "/api/short-link/admin/v1/create" == req.requestURI

    companion object {
        private val log = LoggerFactory.getLogger(UserTransmitFilter::class.java)
    }
}
