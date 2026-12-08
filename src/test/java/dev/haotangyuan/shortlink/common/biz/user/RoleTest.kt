package dev.haotangyuan.shortlink.common.biz.user

import dev.haotangyuan.shortlink.dto.req.UserRegisterReqDTO
import dev.haotangyuan.shortlink.dto.req.UserUpdateReqDTO
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RoleTest {

    @Test
    fun normalUserCanOnlyManageTheirOwnData() {
        assertEquals(setOf(Permission.OWN_LINK_MANAGE), Role.USER.permissions)
    }

    @Test
    fun superAdminHasEveryAdminPermissionButCannotManageOwnLinks() {
        assertEquals(Permission.entries.toSet() - Permission.OWN_LINK_MANAGE, Role.SUPER_ADMIN.permissions)
        assertFalse(Permission.OWN_LINK_MANAGE in Role.SUPER_ADMIN.permissions)
    }

    @Test
    fun unknownOrMissingRoleFallsBackToNormalUser() {
        assertEquals(Role.USER, Role.fromCode(null))
        assertEquals(Role.USER, Role.fromCode(""))
        assertEquals(Role.USER, Role.fromCode("ROOT"))
        // 角色码区分大小写，写错大小写不能意外得到权限
        assertEquals(Role.USER, Role.fromCode("super_admin"))
        assertEquals(Role.SUPER_ADMIN, Role.fromCode("SUPER_ADMIN"))
    }

    /**
     * 注册和更新用户时，请求 DTO 会被 BeanUtil.toBean 拷贝成 UserDO。
     * 如果 DTO 里出现同名的 role 或 status 属性，普通用户就能给自己提权或解除禁用。
     */
    @Test
    fun registerAndUpdateRequestsCannotCarryRoleOrStatus() {
        for (type in listOf(UserRegisterReqDTO::class.java, UserUpdateReqDTO::class.java)) {
            val names = type.methods.map { it.name }.toSet()
            assertFalse("getRole" in names || "setRole" in names, "${type.simpleName} 不能有 role 属性")
            assertFalse("getStatus" in names || "setStatus" in names, "${type.simpleName} 不能有 status 属性")
        }
    }
}
