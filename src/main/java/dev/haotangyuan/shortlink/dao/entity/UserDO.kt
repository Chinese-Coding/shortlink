package dev.haotangyuan.shortlink.dao.entity

import com.baomidou.mybatisplus.annotation.TableName
import dev.haotangyuan.shortlink.common.database.BaseDO

/**
 * 用户持久层实体
 *
 * @author haotangyuan
 */
@TableName("t_user")
data class UserDO(
    /**
     * ID
     */
    var id: Long? = null,

    /**
     * 用户名
     */
    var username: String? = null,

    /**
     * 密码
     */
    var password: String? = null,

    /**
     * 真实姓名
     */
    var realName: String? = null,

    /**
     * 手机号
     */
    var phone: String? = null,

    /**
     * 邮箱
     */
    var mail: String? = null,

    /**
     * 注销时间戳
     */
    var deletionTime: Long? = null,
) : BaseDO() {
    /**
     * 角色：USER 普通用户，SUPER_ADMIN 超级管理员。
     * 只能通过数据库或超管接口修改，不能出现在注册和更新用户的请求 DTO 里。
     */
    var role: String? = null

    /**
     * 账号状态：0 正常，1 已禁用
     */
    var status: Int? = null

    override fun canEqual(other: Any?): Boolean = other is UserDO
}
