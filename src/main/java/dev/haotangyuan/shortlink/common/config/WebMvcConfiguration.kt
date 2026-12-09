package dev.haotangyuan.shortlink.common.config

import dev.haotangyuan.shortlink.common.biz.user.PermissionInterceptor
import dev.haotangyuan.shortlink.dao.mapper.UserMapper
import org.springframework.context.annotation.Configuration
import org.springframework.web.servlet.config.annotation.InterceptorRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

/**
 * Spring MVC 配置：注册权限拦截器
 *
 * @author haotangyuan
 */
@Configuration
class WebMvcConfiguration(
    private val userMapper: UserMapper,
) : WebMvcConfigurer {

    override fun addInterceptors(registry: InterceptorRegistry) {
        // 超管路径默认拒绝：接口没有标注权限一律 403
        registry.addInterceptor(PermissionInterceptor(userMapper, defaultDeny = true))
            .addPathPatterns(SUPER_ADMIN_PATH)
        // 其他业务路径只检查标注了权限的接口（例如创建短链接只允许普通用户），没标注的不受影响
        registry.addInterceptor(PermissionInterceptor(userMapper, defaultDeny = false))
            .addPathPatterns("/api/short-link/admin/v1/**", "/api/short-link/v1/**")
            .excludePathPatterns(SUPER_ADMIN_PATH)
    }

    private companion object {
        const val SUPER_ADMIN_PATH = "/api/short-link/admin/v1/super/**"
    }
}
