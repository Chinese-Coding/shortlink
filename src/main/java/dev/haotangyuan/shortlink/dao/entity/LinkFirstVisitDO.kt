package dev.haotangyuan.shortlink.dao.entity

import com.baomidou.mybatisplus.annotation.TableName

import java.util.Date

/**
 * 首次访问判重表实体
 *
 * @author haotangyuan
 */
@TableName("t_link_first_visit")
data class LinkFirstVisitDO(
    /**
     * id
     */
    var id: Long? = null,

    /**
     * 完整短链接
     */
    var fullShortUrl: String? = null,

    /**
     * 访客标识
     */
    var visitorId: String? = null,

    /**
     * 首次访问时间
     */
    var createTime: Date? = null,
)
