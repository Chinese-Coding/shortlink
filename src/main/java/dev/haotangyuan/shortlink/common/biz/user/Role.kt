package dev.haotangyuan.shortlink.common.biz.user

/**
 * 权限码。代码里只检查权限，不检查角色，
 * 以后新增角色时只需要调整 [Role] 里的权限集合，控制器不用改。
 *
 * 命名为“资源:动作”，带 `-all` 的表示可以跨用户操作。
 * 操作的是不是自己的数据，由各 Service 里的归属校验负责；权限码只决定这一类操作能不能做。
 */
enum class Permission(val code: String) {
    /**
     * 管理自己的短链接、分组、回收站和 API Token（创建、修改、删除）。
     * 只有普通用户拥有，超管只负责管理账号和审查短链接，不能自己创建短链接。
     */
    OWN_LINK_MANAGE("own-link:manage"),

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
    /** 普通用户：只能管理自己的数据，没有任何跨用户权限 */
    USER("USER", setOf(Permission.OWN_LINK_MANAGE)),

    /** 超级管理员：拥有全部管理权限，但不能管理自己的短链接 */
    SUPER_ADMIN("SUPER_ADMIN", Permission.entries.toSet() - Permission.OWN_LINK_MANAGE);

    companion object {
        /** 未知或为空的角色一律按普通用户处理，避免脏数据意外获得权限 */
        fun fromCode(code: String?): Role = entries.firstOrNull { it.code == code } ?: USER
    }
}
