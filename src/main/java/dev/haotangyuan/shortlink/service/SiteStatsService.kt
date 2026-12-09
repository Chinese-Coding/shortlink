package dev.haotangyuan.shortlink.service

import com.baomidou.mybatisplus.core.metadata.IPage
import dev.haotangyuan.shortlink.dto.req.GroupStatsAccessRecordReqDTO
import dev.haotangyuan.shortlink.dto.req.GroupStatsReqDTO
import dev.haotangyuan.shortlink.dto.req.LinkStatsAccessRecordReqDTO
import dev.haotangyuan.shortlink.dto.req.LinkStatsReqDTO
import dev.haotangyuan.shortlink.vo.LinkStatsAccessRecordVO
import dev.haotangyuan.shortlink.vo.LinkStatsVO
import dev.haotangyuan.shortlink.vo.SiteStatsVO

/**
 * 超管统计接口层：全站汇总，以及查看任意分组、任意短链接的统计。
 * 调用方必须已通过 PermissionInterceptor 的 link:read-all 权限校验。
 *
 * @author haotangyuan
 */
interface SiteStatsService {

    /** 全站统计，日期格式 yyyy-MM-dd 或 yyyy-MM-dd HH:mm:ss */
    fun siteStats(startDate: String?, endDate: String?): SiteStatsVO

    /** 任意分组的统计，不校验归属 */
    fun groupStats(req: GroupStatsReqDTO): LinkStatsVO

    /** 任意分组的访问记录，不校验归属 */
    fun groupAccessRecords(req: GroupStatsAccessRecordReqDTO): IPage<LinkStatsAccessRecordVO>

    /** 任意短链接的统计，gid 由后端根据短链接反查，不信任前端传入 */
    fun linkStats(req: LinkStatsReqDTO): LinkStatsVO

    /** 任意短链接的访问记录，gid 由后端根据短链接反查 */
    fun linkAccessRecords(req: LinkStatsAccessRecordReqDTO): IPage<LinkStatsAccessRecordVO>
}
