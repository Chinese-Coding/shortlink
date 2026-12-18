package dev.haotangyuan.shortlink.dao.entity

import com.baomidou.mybatisplus.annotation.TableField
import com.baomidou.mybatisplus.annotation.TableName
import dev.haotangyuan.shortlink.common.database.BaseDO

import java.util.Date

/**
 * 访问设备统计访问实体
 *
 * @author haotangyuan
 */
@TableName("t_link_device_stats")
data class LinkDeviceStatsDO(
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
     * 访问设备
     */
    var device: String? = null,
) : BaseDO() {
    override fun canEqual(other: Any?): Boolean = other is LinkDeviceStatsDO
}
