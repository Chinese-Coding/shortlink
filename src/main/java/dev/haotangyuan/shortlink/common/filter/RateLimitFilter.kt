package dev.haotangyuan.shortlink.common.filter

import com.fasterxml.jackson.databind.ObjectMapper
import com.google.common.util.concurrent.RateLimiter
import dev.haotangyuan.shortlink.common.config.RateLimitProperties
import dev.haotangyuan.shortlink.common.convention.result.Results
import jakarta.servlet.FilterChain
import jakarta.servlet.ServletException
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter

import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

/**
 * 短链接系统限流过滤器
 *
 * 基于 Guava RateLimiter（进程内令牌桶）对三类请求分别限流：
 * 1. 短链跳转：`GET /{短码}`，使用 redirectRateLimiter
 * 2. 创建短链：单个创建和批量创建，使用 createRateLimiter
 * 3. 统计查询：`/api/short-link/admin/v1/stats*`，使用 statsRateLimiter
 * 其他路径不限流，直接放行。限流参数见 application.yaml 的 `short-link.rate-limit`。
 *
 * 注意：令牌桶在 JVM 内，多实例部署时总限额是单实例的 N 倍。
 *
 * @author haotangyuan
 */
// HIGHEST_PRECEDENCE：最先执行，被限流的请求不再进入鉴权、用户风控等后续过滤器
@Order(Ordered.HIGHEST_PRECEDENCE)
@Component
class RateLimitFilter(
    // 三个令牌桶 Bean 由 RateLimitConfiguration 创建，同类型多个 Bean 需用 @Qualifier 按名字区分
    @Qualifier("createRateLimiter") private val createRateLimiter: RateLimiter,
    @Qualifier("redirectRateLimiter") private val redirectRateLimiter: RateLimiter,
    @Qualifier("statsRateLimiter") private val statsRateLimiter: RateLimiter,
    // 配置里只用到各场景的 timeout（等待令牌的最长毫秒数），rps 已在创建令牌桶时用掉
    private val props: RateLimitProperties,
) : OncePerRequestFilter() {

    // 异步和错误分派阶段不再执行。
    // OncePerRequestFilter 默认会在异步分派、错误分派（如 /error 转发）时再次进入过滤器，
    // 这里关掉，避免同一个请求重复消耗令牌。
    override fun shouldNotFilterAsyncDispatch(): Boolean = true

    override fun shouldNotFilterErrorDispatch(): Boolean = true

    @Throws(IOException::class, ServletException::class)
    override fun doFilterInternal(req: HttpServletRequest, resp: HttpServletResponse, filterChain: FilterChain) {
        // 拿不到令牌：直接返回 429，不再调用 filterChain，请求到此为止
        if (!tryAcquire(req)) {
            tooMany(req, resp)
            return
        }
        // 拿到令牌或该路径不限流：交给后面的过滤器处理
        filterChain.doFilter(req, resp)
    }

    /**
     * 按请求类型尝试获取令牌。返回 true 表示放行，false 表示被限流。
     *
     * `tryAcquire(permits, timeout, unit)`：最多等待 timeout 毫秒，
     * 等待期间令牌桶补充出足够的令牌就返回 true，等不到就返回 false。
     */
    private fun tryAcquire(req: HttpServletRequest): Boolean {
        // 1. 短链跳转：每次消耗 1 个令牌
        if (isRedirectPath(req)) {
            return redirectRateLimiter.tryAcquire(1, props.redirect.timeout.toLong(), TimeUnit.MILLISECONDS)
        }

        val path = req.requestURI
        val permitCount = creationPermitCount(path)
        return when {
            // 2. 创建短链：单个创建消耗 1 个令牌，批量创建消耗 5 个令牌
            permitCount > 0 -> createRateLimiter.tryAcquire(
                permitCount,
                props.create.timeout.toLong(),
                TimeUnit.MILLISECONDS,
            )
            // 3. 统计查询：按前缀匹配，每次消耗 1 个令牌
            path.startsWith("/api/short-link/admin/v1/stats") ->
                statsRateLimiter.tryAcquire(1, props.stats.timeout.toLong(), TimeUnit.MILLISECONDS)
            // 其他路径不限流
            else -> true
        }
    }

    /**
     * 创建类接口每次请求要消耗的令牌数，返回 0 表示不是创建接口。
     * 批量创建一次请求的开销比单个创建大，所以固定按 5 个令牌计。
     */
    private fun creationPermitCount(path: String?): Int = when (path) {
        "/api/short-link/v1/create", "/api/short-link/admin/v1/create" -> 1
        "/api/short-link/v1/create/batch", "/api/short-link/admin/v1/create/batch" -> 5
        else -> 0
    }

    /**
     * 判断是否为短链跳转请求：必须是 GET，且路径形如 `/abc123`（1~8 位字母数字，没有二级路径）。
     * 长度放宽到 8 位，是为了兼容 6、7 位短码。
     */
    private fun isRedirectPath(req: HttpServletRequest): Boolean =
        "GET".equals(req.method, ignoreCase = true) && SHORT_URI_PATH.matcher(req.requestURI).matches()

    /**
     * 构造 429 响应。按请求类型返回不同格式：
     * - 跳转请求：用户在浏览器里直接访问，返回一个带“立即重试”按钮的 HTML 页面
     * - 其他请求：调用方是前端或 API 客户端，返回统一的 JSON 错误体
     */
    private fun tooMany(req: HttpServletRequest, resp: HttpServletResponse) {
        resp.status = 429
        if (isRedirectPath(req)) {
            resp.contentType = "text/html;charset=UTF-8"
            // 把原请求路径加查询串编码后塞进页面脚本，“重试”按钮据此跳回原地址
            val query = req.queryString?.let { "?$it" }.orEmpty()
            val source = URLEncoder.encode(req.requestURI + query, StandardCharsets.UTF_8)
            // 模板里的 %s 就是上面编码后的地址；URL 编码后不含引号，不会破坏 JS 字符串
            resp.writer.write(String.format(TOO_MANY_HTML, source))
        } else {
            resp.contentType = "application/json;charset=UTF-8"
            val body = Results.failure("B100000", "当前流量较高，请稍后再试...")
            resp.writer.write(OBJECT_MAPPER.writeValueAsString(body))
        }
    }

    companion object {
        // 短链跳转路径的匹配规则：开头一个 /，后面 1~8 位字母数字，到结尾为止
        private val SHORT_URI_PATH = Pattern.compile("^/[A-Za-z0-9]{1,8}$")
        private val OBJECT_MAPPER = ObjectMapper()
        // 429 页面模板，`%s` 由 String.format 替换为需要重试的原始地址。
        // 注意：模板里不能再出现其他 `%`，否则 String.format 会报错
        private val TOO_MANY_HTML = """
            <!doctype html><meta charset="utf-8">
            <title>Too Many Requests</title>
            <meta name="robots" content="noindex,nofollow">
            <style>body{font-family:system-ui;margin:6vh auto;max-width:600px;padding:0 16px;line-height:1.6}button{padding:.6em 1em;border:0;border-radius:10px;cursor:pointer}</style>
            <h1>访问太频繁</h1>
            <p>当前访问人数较多，请稍后再试。</p>
            <p>
              <button id="retry">立即重试</button>
              <button id="copy">复制短链</button>
            </p>
            <script>
              const src = decodeURIComponent('%s');
              document.getElementById('retry').onclick = () => location.href = src;
              document.getElementById('copy').onclick = async () => { try { await navigator.clipboard.writeText(location.origin + src); alert('已复制'); } catch(e){ alert('复制失败'); } }
            </script>
        """.trimIndent() + "\n"
    }
}
