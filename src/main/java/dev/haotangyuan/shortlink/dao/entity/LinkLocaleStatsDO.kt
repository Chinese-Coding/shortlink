package dev.haotangyuan.shortlink.dao.entity

import com.baomidou.mybatisplus.annotation.TableField
import com.baomidou.mybatisplus.annotation.TableName
import dev.haotangyuan.shortlink.common.database.BaseDO

import java.util.Date

/**
 * 地区访问统计实体
 *
 * @author haotangyuan
 */
@TableName("t_link_locale_stats")
data class LinkLocaleStatsDO(
    /**
     * id
     */
    var id: Long? = null,

    /**
     * 完整短链接
     */
    var fullShortUrl: String? = null,

    /**
     * 日期
     */
    @field:TableField("stats_date")
    var date: Date? = null,

    /**
     * 访问量
     */
    var cnt: Int? = null,

    /**
     * 省份名称
     */
    var province: String? = null,

    /**
     * 市名称
     */
    var city: String? = null,

    /**
     * 城市编码
     */
    var adcode: String? = null,

    /**
     * 国家标识
     */
    var country: String? = null,
) : BaseDO() {
    override fun canEqual(other: Any?): Boolean = other is LinkLocaleStatsDO
}
