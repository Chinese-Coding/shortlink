package dev.haotangyuan.shortlink.vo

import com.fasterxml.jackson.databind.annotation.JsonSerialize
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer

import java.util.Date

/**
 * 超管：审计日志返回对象
 *
 * @author haotangyuan
 */
open class AdminAuditLogVO(
    @field:JsonSerialize(using = ToStringSerializer::class)
    open var id: Long? = null,
    open var operatorName: String? = null,
    open var action: String? = null,
    open var targetType: String? = null,
    open var target: String? = null,
    open var detail: String? = null,
    open var createTime: Date? = null,
)
