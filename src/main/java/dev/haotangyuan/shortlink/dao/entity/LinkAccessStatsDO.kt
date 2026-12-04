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
open class LinkAccessStatsDO(
    /**
     * id
     */
    open var id: Long? = null,

    /**
     * 完整短链接
     */
    open var fullShortUrl: String? = null,

    /**
     * 日期
     */
    @field:TableField("stats_date")
    open var date: Date? = null,

    /**
     * 访问量
     */
    open var pv: Int? = null,

    /**
     * 独立访客数
     */
    open var uv: Int? = null,

    /**
     * 独立ip数
     */
    open var uip: Int? = null,

    /**
     * 小时
     */
    @field:TableField("stats_hour")
    open var hour: Int? = null,

    /**
     * 星期
     */
    @field:TableField("stats_weekday")
    open var weekday: Int? = null,
) {

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LinkAccessStatsDO || !other.canEqual(this)) return false
        return id == other.id &&
            fullShortUrl == other.fullShortUrl &&
            date == other.date &&
            pv == other.pv &&
            uv == other.uv &&
            uip == other.uip &&
            hour == other.hour &&
            weekday == other.weekday
    }

    protected open fun canEqual(other: Any?): Boolean = other is LinkAccessStatsDO

    override fun hashCode(): Int {
        var result = 1
        result = result * 59 + (id?.hashCode() ?: 43)
        result = result * 59 + (fullShortUrl?.hashCode() ?: 43)
        result = result * 59 + (date?.hashCode() ?: 43)
        result = result * 59 + (pv?.hashCode() ?: 43)
        result = result * 59 + (uv?.hashCode() ?: 43)
        result = result * 59 + (uip?.hashCode() ?: 43)
        result = result * 59 + (hour?.hashCode() ?: 43)
        result = result * 59 + (weekday?.hashCode() ?: 43)
        return result
    }

    override fun toString(): String =
        "LinkAccessStatsDO(id=$id, fullShortUrl=$fullShortUrl, date=$date, pv=$pv, " +
            "uv=$uv, uip=$uip, hour=$hour, weekday=$weekday)"
}
