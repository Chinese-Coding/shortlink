package dev.haotangyuan.shortlink.dao.entity

import com.baomidou.mybatisplus.annotation.TableField
import com.baomidou.mybatisplus.annotation.TableName
import dev.haotangyuan.shortlink.common.database.BaseDO

import java.util.Date

/**
 * API 访问令牌持久层实体
 */
@TableName("t_api_token")
data class TokenDO(
    /**
     * id
     */
    var id: Long? = null,

    /**
     * 用户名
     */
    var username: String? = null,

    /**
     * token 哈希（SHA-256 十六进制）
     */
    var tokenHash: String? = null,

    /**
     * token 后四位（用于识别显示）
     */
    var tokenLast4: String? = null,

    /**
     * 令牌名称
     */
    var name: String? = null,

    /**
     * 启用标识 0：启用 1：未启用
     */
    var enableStatus: Int? = null,

    /**
     * 有效期（时间戳），null 表示永不过期
     */
    var validDate: Date? = null,

    /**
     * 描述
     */
    @field:TableField("\"describe\"")
    var describe: String? = null,
) : BaseDO() {
    override fun canEqual(other: Any?): Boolean = other is TokenDO
}
