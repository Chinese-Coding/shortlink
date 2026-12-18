package dev.haotangyuan.shortlink.controller.core

import jakarta.servlet.http.HttpServletResponse
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.core.io.ClassPathResource
import org.springframework.http.MediaType
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import java.io.IOException

/**
 * Scalar 接口文档页，内容就是去读 /v3/api-docs。
 *
 * 接口文档关闭时（springdoc.api-docs.enabled=false）不注册这个页面，
 * 否则生产环境仍会多出一个没用的公开页面。
 */
@Controller
@ConditionalOnProperty(name = ["springdoc.api-docs.enabled"], havingValue = "true", matchIfMissing = true)
class ScalarController {
    @GetMapping("/scalar.html")
    @Throws(IOException::class)
    fun scalar(response: HttpServletResponse) {
        response.contentType = MediaType.TEXT_HTML_VALUE
        ClassPathResource("static/scalar.html").inputStream.use { input ->
            response.outputStream.write(input.readAllBytes())
        }
    }
}
