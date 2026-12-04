package dev.haotangyuan.shortlink.service

import com.baomidou.mybatisplus.core.metadata.IPage
import dev.haotangyuan.shortlink.dto.req.AdminLinkPageReqDTO
import dev.haotangyuan.shortlink.dto.req.AdminLinkTakedownReqDTO
import dev.haotangyuan.shortlink.dto.req.AdminPasswordResetReqDTO
import dev.haotangyuan.shortlink.dto.req.AdminUserPageReqDTO
import dev.haotangyuan.shortlink.dto.req.PageReqDTO
import dev.haotangyuan.shortlink.vo.AdminAuditLogVO
import dev.haotangyuan.shortlink.vo.AdminLinkVO
import dev.haotangyuan.shortlink.vo.AdminUserVO

/**
 * 超级管理员接口层。调用方必须已通过 PermissionInterceptor 的权限校验。
 * 所有写操作都会记录审计日志。
 *
 * @author haotangyuan
 */
interface SuperAdminService {
    /** 分页查询用户，可按用户名关键词过滤 */
    fun pageUsers(req: AdminUserPageReqDTO): IPage<AdminUserVO>

    /**
     * 禁用用户：禁止登录，并立即让该用户的会话和 API Token 失效。
     * 不能禁用超级管理员。可以重复调用，用于上一次清理 Redis 失败后重试。
     */
    fun disableUser(username: String)

    /** 启用用户。该用户的 API Token 保持禁用，需要用户自己重新启用 */
    fun enableUser(username: String)

    /** 重置用户密码，并让该用户的会话失效。不能重置超级管理员的密码 */
    fun resetPassword(username: String, req: AdminPasswordResetReqDTO)

    /** 分页查询某个用户或某个分组下的短链接，包含所有状态 */
    fun pageLinks(req: AdminLinkPageReqDTO): IPage<AdminLinkVO>

    /**
     * 下架短链接：状态置为 2，跳转立即失效，所有者无法自己恢复或删除。
     * 可以重复调用，用于上一次清理缓存失败后重试。
     */
    fun takedownLink(req: AdminLinkTakedownReqDTO)

    /** 撤销下架：链接回到所有者的回收站，由所有者决定是否恢复 */
    fun restoreTakedownLink(req: AdminLinkTakedownReqDTO)

    /** 分页查询审计日志，按时间倒序 */
    fun pageAuditLogs(req: PageReqDTO): IPage<AdminAuditLogVO>
}
