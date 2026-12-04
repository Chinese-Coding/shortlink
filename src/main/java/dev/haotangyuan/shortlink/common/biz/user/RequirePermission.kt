package dev.haotangyuan.shortlink.common.biz.user

/**
 * 标记接口需要的权限。
 * 超管路径（`/api/short-link/admin/v1/super/` 下）默认拒绝，没有标注本注解的接口一律返回 403。
 */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
annotation class RequirePermission(val value: Permission)
