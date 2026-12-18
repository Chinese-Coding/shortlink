package dev.haotangyuan.shortlink.vo

/**
 * 短链接批量创建响应对象
 *
 * @author haotangyuan
 */
data class LinkBatchCreateVO(
    /**
     * 成功数量
     */
    var total: Int? = null,

    /**
     * 批量创建返回参数
     */
    var baseLinkInfos: MutableList<LinkBaseInfoVO>? = null,
)
