package dev.haotangyuan.shortlink.common.biz.user

/**
 * 权限码。代码里只检查权限，不检查角色，
 * 以后新增角色时只需要调整 [Role] 里的权限集合，控制器不用改。
 *
 * 命名为“资源:动作”，带 `-all` 的表示可以跨用户操作。
 * 普通用户操作自己的数据不需要权限码，由各 Service 里的归属校验负责。
 */
enum class Permission(val code: String) {
    USER_READ("user:read"),
    USER_DISABLE("user:disable"),
    USER_RESET_PASSWORD("user:reset-password"),
    LINK_READ_ALL("link:read-all"),
    LINK_TAKEDOWN("link:takedown"),
    AUDIT_READ("audit:read"),
}

/**
 * 用户角色，对应 t_user.role 字段。
 * 角色到权限的映射目前写在代码里，需要在运行时由管理员调整时再迁移到数据库。
 */
enum class Role(val code: String, val permissions: Set<Permission>) {
    /** 普通用户：没有任何跨用户权限 */
    USER("USER", emptySet()),

    /** 超级管理员：拥有全部权限 */
    SUPER_ADMIN("SUPER_ADMIN", Permission.entries.toSet());

    companion object {
        /** 未知或为空的角色一律按普通用户处理，避免脏数据意外获得权限 */
        fun fromCode(code: String?): Role = entries.firstOrNull { it.code == code } ?: USER
    }
}
