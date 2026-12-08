package dev.haotangyuan.shortlink.service

import com.baomidou.mybatisplus.core.metadata.IPage
import dev.haotangyuan.shortlink.dto.req.GroupStatsAccessRecordReqDTO
import dev.haotangyuan.shortlink.dto.req.GroupStatsReqDTO
import dev.haotangyuan.shortlink.dto.req.LinkStatsAccessRecordReqDTO
import dev.haotangyuan.shortlink.dto.req.LinkStatsReqDTO
import dev.haotangyuan.shortlink.vo.LinkStatsAccessRecordVO
import dev.haotangyuan.shortlink.vo.LinkStatsVO

/**
 * 访问统计接口层
 *
 * @author haotangyuan
 */
interface LinkStatsService {

    /**
     * 获取单个短链接监控数据
     *
     * @param linkStatsReqDTO 获取短链接监控数据入参
     * @return 短链接监控数据
     */
    fun oneShortLinkStats(linkStatsReqDTO: LinkStatsReqDTO): LinkStatsVO?

    /**
     * 访问单个短链接指定时间内访问记录监控数据
     *
     * @param linkStatsAccessRecordReqDTO 获取短链接监控访问记录数据入参
     * @return 访问记录监控数据
     */
    fun shortLinkStatsAccessRecord(
        linkStatsAccessRecordReqDTO: LinkStatsAccessRecordReqDTO,
    ): IPage<LinkStatsAccessRecordVO>

    /**
     * 获取分组短链接监控数据
     *
     * @param groupStatsReqDTO 获取分组短链接监控数据入参
     * @return 短链接监控数据
     */
    fun groupShortLinkStats(groupStatsReqDTO: GroupStatsReqDTO): LinkStatsVO?

    /**
     * 访问分组短链接指定时间内访问记录监控数据
     *
     * @param groupStatsAccessRecordReqDTO 获取分组短链接监控访问记录数据入参
     * @return 访问记录监控数据
     */
    fun groupShortLinkStatsAccessRecord(
        groupStatsAccessRecordReqDTO: GroupStatsAccessRecordReqDTO,
    ): IPage<LinkStatsAccessRecordVO>

    // 以下四个方法不做分组归属校验，只给已经在别处授权过的调用方使用
    // （超管统计接口，要求 link:read-all 权限）。普通业务代码必须用上面带校验的方法。

    /** 单条短链接统计，不校验归属 */
    fun linkStatsWithoutOwnershipCheck(linkStatsReqDTO: LinkStatsReqDTO): LinkStatsVO

    /** 单条短链接访问记录，不校验归属 */
    fun linkAccessRecordWithoutOwnershipCheck(
        linkStatsAccessRecordReqDTO: LinkStatsAccessRecordReqDTO,
    ): IPage<LinkStatsAccessRecordVO>

    /** 分组统计，不校验归属 */
    fun groupStatsWithoutOwnershipCheck(groupStatsReqDTO: GroupStatsReqDTO): LinkStatsVO

    /** 分组访问记录，不校验归属 */
    fun groupAccessRecordWithoutOwnershipCheck(
        groupStatsAccessRecordReqDTO: GroupStatsAccessRecordReqDTO,
    ): IPage<LinkStatsAccessRecordVO>
}
