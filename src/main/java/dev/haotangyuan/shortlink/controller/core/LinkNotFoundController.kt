package dev.haotangyuan.shortlink.controller.core

import jakarta.servlet.http.HttpServletResponse
import org.springframework.core.io.ClassPathResource
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping
import java.io.IOException

/**
 * 短链接未找到控制层
 *
 * @author haotangyuan
 */
@Controller
class LinkNotFoundController {

    /**
     * 短链接未找到页面，直接输出 `static/notfound.html`。
     *
     * 不能返回视图名或 forward 到 `/notfound.html`：
     * - 原来放在 `templates/` 下返回视图名 "notfound"，会被解析成 `/templates/notfound.html` 再交给
     *   静态资源处理器，而 `templates/` 不在静态资源目录里，抛出 NoResourceFoundException；
     * - `/notfound.html` 会先被短链接跳转的 `GET /{shortUri}` 匹配，当成短码查不到，又重定向回这里，死循环。
     * 做法与 ScalarController 一致。
     */
    @RequestMapping("/page/notfound")
    @Throws(IOException::class)
    fun notfound(response: HttpServletResponse) {
        response.status = HttpServletResponse.SC_NOT_FOUND
        response.contentType = "text/html;charset=UTF-8"
        ClassPathResource("static/notfound.html").inputStream.use { input ->
            response.outputStream.write(input.readAllBytes())
        }
    }
}
