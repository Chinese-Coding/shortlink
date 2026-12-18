package dev.haotangyuan.shortlink.dao.entity

import com.baomidou.mybatisplus.annotation.TableField
import com.baomidou.mybatisplus.annotation.TableName

import java.util.Date

/**
 * 短链接基础访问(PV UV UIP)实体
 *
 * @author haotangyuan
 */
@TableName("t_link_access_stats")
data class LinkAccessStatsDO(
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
    var pv: Int? = null,

    /**
     * 独立访客数
     */
    var uv: Int? = null,

    /**
     * 独立ip数
     */
    var uip: Int? = null,

    /**
     * 小时
     */
    @field:TableField("stats_hour")
    var hour: Int? = null,

    /**
     * 星期
     */
    @field:TableField("stats_weekday")
    var weekday: Int? = null,
)
