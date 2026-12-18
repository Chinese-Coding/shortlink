package dev.haotangyuan.shortlink.dao.entity

import com.baomidou.mybatisplus.annotation.TableField
import com.baomidou.mybatisplus.annotation.TableName
import dev.haotangyuan.shortlink.common.database.BaseDO

import java.util.Date

/**
 * 短链接实体
 *
 * @author haotangyuan
 */
@TableName("t_link")
data class LinkDO(
    /**
     * id
     */
    var id: Long? = null,

    /**
     * 域名
     */
    var domain: String? = null,

    /**
     * 短链接
     */
    var shortUri: String? = null,

    /**
     * 完整短链接
     */
    var fullShortUrl: String? = null,

    /**
     * 原始链接
     */
    var originUrl: String? = null,

    /**
     * 点击量
     */
    var clickNum: Int? = null,

    /**
     * 分组标识
     */
    var gid: String? = null,

    /**
     * 启用标识 0：启用 1：未启用
     */
    var enableStatus: Int? = null,

    /**
     * 创建类型 0：接口创建 1：控制台创建
     */
    var createdType: Int? = null,

    /**
     * 有效期类型 0：永久有效 1：自定义
     */
    var validDateType: Int? = null,

    /**
     * 有效期
     */
    var validDate: Date? = null,

    /**
     * 描述
     */
    @field:TableField("\"describe\"")
    var describe: String? = null,

    /**
     * 网站标识
     */
    var favicon: String? = null,

    /**
     * 历史PV
     */
    var totalPv: Int? = null,

    /**
     * 历史UV
     */
    var totalUv: Int? = null,

    /**
     * 历史UIP
     */
    var totalUip: Int? = null,

    /**
     * 今日PV
     */
    @field:TableField(exist = false)
    var todayPv: Int? = null,

    /**
     * 今日UV
     */
    @field:TableField(exist = false)
    var todayUv: Int? = null,

    /**
     * 今日UIP
     */
    @field:TableField(exist = false)
    var todayUip: Int? = null,

    /**
     * 删除时间
     */
    var delTime: Long? = null,
) : BaseDO() {
    override fun canEqual(other: Any?): Boolean = other is LinkDO
}
