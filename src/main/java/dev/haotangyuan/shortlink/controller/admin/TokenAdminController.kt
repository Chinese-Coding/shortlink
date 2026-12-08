package dev.haotangyuan.shortlink.controller.admin

import dev.haotangyuan.shortlink.common.biz.user.Permission
import dev.haotangyuan.shortlink.common.biz.user.RequirePermission
import dev.haotangyuan.shortlink.common.convention.result.Result
import dev.haotangyuan.shortlink.common.convention.result.Results
import dev.haotangyuan.shortlink.dto.req.TokenCreateReqDTO
import dev.haotangyuan.shortlink.service.TokenService
import dev.haotangyuan.shortlink.vo.TokenVO
import org.springframework.web.bind.annotation.*

/**
 * API Token 管理控制层（Admin 控制台）
 */
@RestController
class TokenAdminController(private val tokenService: TokenService) {

    /**
     * 创建令牌（返回明文 token，仅一次）
     */
    @RequirePermission(Permission.OWN_LINK_MANAGE)
    @PostMapping("/api/short-link/admin/v1/token")
    fun createToken(@RequestBody req: TokenCreateReqDTO): Result<String> =
        Results.success(tokenService.createToken(req))

    /**
     * 列表（脱敏展示 token）
     */
    @GetMapping("/api/short-link/admin/v1/token")
    fun listTokens(): Result<List<TokenVO>> =
        Results.success(tokenService.listTokens())

    /**
     * 删除（吊销）令牌
     */
    @RequirePermission(Permission.OWN_LINK_MANAGE)
    @DeleteMapping("/api/short-link/admin/v1/token/{id}")
    fun deleteToken(@PathVariable("id") id: Long): Result<Void> {
        tokenService.deleteToken(id)
        return Results.success()
    }

    /**
     * 启用/禁用令牌
     */
    @RequirePermission(Permission.OWN_LINK_MANAGE)
    @PatchMapping("/api/short-link/admin/v1/token/{id}/status")
    fun updateStatus(@PathVariable("id") id: Long, @RequestParam("enable") enable: Boolean): Result<Void> {
        tokenService.updateStatus(id, enable)
        return Results.success()
    }
}
