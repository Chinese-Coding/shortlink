package dev.haotangyuan.shortlink.dao.entity

import com.baomidou.mybatisplus.annotation.TableName
import dev.haotangyuan.shortlink.common.database.BaseDO

/**
 * 超管操作审计日志持久层实体。只增不改，不提供修改和删除接口。
 *
 * @author haotangyuan
 */
@TableName("t_admin_audit_log")
open class AdminAuditLogDO(
    /** ID */
    open var id: Long? = null,

    /** 操作人用户名 */
    open var operatorName: String? = null,

    /** 操作类型，如 USER_DISABLE、LINK_TAKEDOWN */
    open var action: String? = null,

    /** 对象类型：USER 或 LINK */
    open var targetType: String? = null,

    /** 对象标识：用户名或完整短链接 */
    open var target: String? = null,

    /** 补充说明，如原因、变更前状态。不记录密码等敏感信息 */
    open var detail: String? = null,
) : BaseDO()
