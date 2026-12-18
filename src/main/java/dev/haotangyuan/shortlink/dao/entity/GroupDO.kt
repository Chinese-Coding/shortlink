package dev.haotangyuan.shortlink.dao.entity

import com.baomidou.mybatisplus.annotation.TableName
import dev.haotangyuan.shortlink.common.database.BaseDO

/**
 * 分组实体
 *
 * @author haotangyuan
 */
@TableName("t_group")
data class GroupDO(
    /**
     * id
     */
    var id: Long? = null,

    /**
     * 分组标识
     */
    var gid: String? = null,

    /**
     * 分组名称
     */
    var name: String? = null,

    /**
     * 创建分组用户名
     */
    var username: String? = null,

    /**
     * 分组排序
     */
    var sortOrder: Int? = null,
) : BaseDO() {
    override fun canEqual(other: Any?): Boolean = other is GroupDO
}
