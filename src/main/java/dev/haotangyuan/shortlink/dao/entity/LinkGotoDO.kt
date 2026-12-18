package dev.haotangyuan.shortlink.dao.entity

import com.baomidou.mybatisplus.annotation.TableName

/**
 * 短链接跳转实体
 *
 * @author haotangyuan
 */
@TableName("t_link_goto")
data class LinkGotoDO(
    /**
     * ID
     */
    var id: Long? = null,

    /**
     * 分组标识
     */
    var gid: String? = null,

    /**
     * 完整短链接
     */
    var fullShortUrl: String? = null,
)
