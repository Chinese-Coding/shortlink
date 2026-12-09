package dev.haotangyuan.shortlink.common.biz.user

import dev.haotangyuan.shortlink.controller.admin.SiteStatsController
import dev.haotangyuan.shortlink.controller.admin.SuperAdminController
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.core.annotation.AnnotatedElementUtils
import org.springframework.web.bind.annotation.RequestMapping

/**
 * 超管路径下的接口必须标注 [RequirePermission]。
 * 运行时 PermissionInterceptor 对没标注的接口返回 403，这里在测试阶段就提前发现漏标。
 */
class SuperAdminEndpointGuardTest {

    @Test
    fun everySuperAdminEndpointDeclaresAPermission() {
        val missing = listOf(SuperAdminController::class.java, SiteStatsController::class.java)
            .flatMap { type -> type.declaredMethods.map { type to it } }
            .filter { (_, method) ->
                val mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping::class.java)
                mapping != null && (mapping.path + mapping.value).any { it.startsWith(SUPER_PATH) }
            }
            .filter { (_, method) -> method.getAnnotation(RequirePermission::class.java) == null }
            .map { (type, method) -> "${type.simpleName}.${method.name}" }

        assertTrue(missing.isEmpty(), "以下超管接口没有标注 @RequirePermission：$missing")
    }

    @Test
    fun siteStatsEndpointsAreUnderTheSuperAdminPath() {
        val paths = SiteStatsController::class.java.declaredMethods
            .mapNotNull { AnnotatedElementUtils.findMergedAnnotation(it, RequestMapping::class.java) }
            .flatMap { (it.path + it.value).toList() }
        assertTrue(paths.isNotEmpty())
        assertTrue(paths.all { it.startsWith(SUPER_PATH) }, "统计接口必须在超管路径下：$paths")
    }

    private companion object {
        const val SUPER_PATH = "/api/short-link/admin/v1/super/"
    }
}
