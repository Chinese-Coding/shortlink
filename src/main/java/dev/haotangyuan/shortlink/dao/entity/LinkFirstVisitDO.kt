package dev.haotangyuan.shortlink.dao.entity

import com.baomidou.mybatisplus.annotation.TableName

import java.util.Date

/**
 * 首次访问判重表实体
 *
 * @author haotangyuan
 */
@TableName("t_link_first_visit")
open class LinkFirstVisitDO(
    /**
     * id
     */
    open var id: Long? = null,

    /**
     * 完整短链接
     */
    open var fullShortUrl: String? = null,

    /**
     * 访客标识
     */
    open var visitorId: String? = null,

    /**
     * 首次访问时间
     */
    open var createTime: Date? = null,
) {

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LinkFirstVisitDO || !other.canEqual(this)) return false
        return id == other.id &&
            fullShortUrl == other.fullShortUrl &&
            visitorId == other.visitorId &&
            createTime == other.createTime
    }

    protected open fun canEqual(other: Any?): Boolean = other is LinkFirstVisitDO

    override fun hashCode(): Int {
        var result = 1
        result = result * 59 + (id?.hashCode() ?: 43)
        result = result * 59 + (fullShortUrl?.hashCode() ?: 43)
        result = result * 59 + (visitorId?.hashCode() ?: 43)
        result = result * 59 + (createTime?.hashCode() ?: 43)
        return result
    }

    override fun toString(): String =
        "LinkFirstVisitDO(id=$id, fullShortUrl=$fullShortUrl, visitorId=$visitorId, createTime=$createTime)"
}
