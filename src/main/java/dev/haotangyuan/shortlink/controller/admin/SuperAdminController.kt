package dev.haotangyuan.shortlink.controller.admin

import com.baomidou.mybatisplus.core.metadata.IPage
import dev.haotangyuan.shortlink.common.biz.user.Permission
import dev.haotangyuan.shortlink.common.biz.user.RequirePermission
import dev.haotangyuan.shortlink.common.convention.result.Result
import dev.haotangyuan.shortlink.common.convention.result.Results
import dev.haotangyuan.shortlink.dto.req.AdminLinkPageReqDTO
import dev.haotangyuan.shortlink.dto.req.AdminLinkTakedownReqDTO
import dev.haotangyuan.shortlink.dto.req.AdminPasswordResetReqDTO
import dev.haotangyuan.shortlink.dto.req.AdminUserPageReqDTO
import dev.haotangyuan.shortlink.dto.req.PageReqDTO
import dev.haotangyuan.shortlink.service.SuperAdminService
import dev.haotangyuan.shortlink.vo.AdminAuditLogVO
import dev.haotangyuan.shortlink.vo.AdminLinkVO
import dev.haotangyuan.shortlink.vo.AdminUserVO
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController

/**
 * 超级管理员控制层。
 *
 * 路径都在 `/api/short-link/admin/v1/super/` 下，由 PermissionInterceptor 统一拦截，
 * 每个方法必须标注 [RequirePermission]，没标注的一律返回 403。
 * 只接受登录会话，不接受 API Token。
 *
 * @author haotangyuan
 */
@RestController
class SuperAdminController(private val superAdminService: SuperAdminService) {

    /** 分页查询用户 */
    @RequirePermission(Permission.USER_READ)
    @GetMapping("/api/short-link/admin/v1/super/users")
    fun pageUsers(req: AdminUserPageReqDTO): Result<IPage<AdminUserVO>> =
        Results.success(superAdminService.pageUsers(req))

    /** 禁用用户并让其会话和 API Token 立即失效 */
    @RequirePermission(Permission.USER_DISABLE)
    @PostMapping("/api/short-link/admin/v1/super/users/{username}/disable")
    fun disableUser(@PathVariable("username") username: String): Result<Void> {
        superAdminService.disableUser(username)
        return Results.success()
    }

    /** 启用用户 */
    @RequirePermission(Permission.USER_DISABLE)
    @PostMapping("/api/short-link/admin/v1/super/users/{username}/enable")
    fun enableUser(@PathVariable("username") username: String): Result<Void> {
        superAdminService.enableUser(username)
        return Results.success()
    }

    /** 重置用户密码 */
    @RequirePermission(Permission.USER_RESET_PASSWORD)
    @PostMapping("/api/short-link/admin/v1/super/users/{username}/reset-password")
    fun resetPassword(
        @PathVariable("username") username: String,
        @RequestBody req: AdminPasswordResetReqDTO,
    ): Result<Void> {
        superAdminService.resetPassword(username, req)
        return Results.success()
    }

    /** 分页查询某个用户或某个分组下的短链接 */
    @RequirePermission(Permission.LINK_READ_ALL)
    @GetMapping("/api/short-link/admin/v1/super/links")
    fun pageLinks(req: AdminLinkPageReqDTO): Result<IPage<AdminLinkVO>> =
        Results.success(superAdminService.pageLinks(req))

    /** 下架短链接 */
    @RequirePermission(Permission.LINK_TAKEDOWN)
    @PostMapping("/api/short-link/admin/v1/super/links/takedown")
    fun takedownLink(@RequestBody req: AdminLinkTakedownReqDTO): Result<Void> {
        superAdminService.takedownLink(req)
        return Results.success()
    }

    /** 撤销下架，链接回到所有者的回收站 */
    @RequirePermission(Permission.LINK_TAKEDOWN)
    @PostMapping("/api/short-link/admin/v1/super/links/restore")
    fun restoreTakedownLink(@RequestBody req: AdminLinkTakedownReqDTO): Result<Void> {
        superAdminService.restoreTakedownLink(req)
        return Results.success()
    }

    /** 分页查询审计日志 */
    @RequirePermission(Permission.AUDIT_READ)
    @GetMapping("/api/short-link/admin/v1/super/audit-logs")
    fun pageAuditLogs(req: PageReqDTO): Result<IPage<AdminAuditLogVO>> =
        Results.success(superAdminService.pageAuditLogs(req))
}
