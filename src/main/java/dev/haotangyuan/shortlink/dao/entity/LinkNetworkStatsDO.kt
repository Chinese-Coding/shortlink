package dev.haotangyuan.shortlink.dao.entity

import com.baomidou.mybatisplus.annotation.TableField
import com.baomidou.mybatisplus.annotation.TableName
import dev.haotangyuan.shortlink.common.database.BaseDO

import java.util.Date

/**
 * 访问网络统计访问实体
 *
 * @author haotangyuan
 */
@TableName("t_link_network_stats")
data class LinkNetworkStatsDO(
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
     * 访问网络
     */
    var network: String? = null,
) : BaseDO() {
    override fun canEqual(other: Any?): Boolean = other is LinkNetworkStatsDO
}
