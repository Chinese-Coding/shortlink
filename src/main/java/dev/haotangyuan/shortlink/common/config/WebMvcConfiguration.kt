package dev.haotangyuan.shortlink.common.config

import dev.haotangyuan.shortlink.common.biz.user.PermissionInterceptor
import org.springframework.context.annotation.Configuration
import org.springframework.web.servlet.config.annotation.InterceptorRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

/**
 * Spring MVC 配置：注册超管路径的权限拦截器
 *
 * @author haotangyuan
 */
@Configuration
class WebMvcConfiguration(
    private val permissionInterceptor: PermissionInterceptor,
) : WebMvcConfigurer {

    override fun addInterceptors(registry: InterceptorRegistry) {
        // 只拦截超管路径，其他路径的行为完全不变
        registry.addInterceptor(permissionInterceptor)
            .addPathPatterns("/api/short-link/admin/v1/super/**")
    }
}
