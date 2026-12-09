package dev.haotangyuan.shortlink.controller.admin

import com.baomidou.mybatisplus.core.metadata.IPage
import dev.haotangyuan.shortlink.common.biz.user.Permission
import dev.haotangyuan.shortlink.common.biz.user.RequirePermission
import dev.haotangyuan.shortlink.common.convention.result.Result
import dev.haotangyuan.shortlink.common.convention.result.Results
import dev.haotangyuan.shortlink.dto.req.GroupStatsAccessRecordReqDTO
import dev.haotangyuan.shortlink.dto.req.GroupStatsReqDTO
import dev.haotangyuan.shortlink.dto.req.LinkStatsAccessRecordReqDTO
import dev.haotangyuan.shortlink.dto.req.LinkStatsReqDTO
import dev.haotangyuan.shortlink.service.SiteStatsService
import dev.haotangyuan.shortlink.vo.LinkStatsAccessRecordVO
import dev.haotangyuan.shortlink.vo.LinkStatsVO
import dev.haotangyuan.shortlink.vo.SiteStatsVO
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/**
 * 超管统计控制层。路径在 `/super/` 下，由 PermissionInterceptor 默认拒绝，每个方法都要求 link:read-all。
 *
 * @author haotangyuan
 */
@RestController
class SiteStatsController(private val siteStatsService: SiteStatsService) {

    /** 全站统计 */
    @RequirePermission(Permission.LINK_READ_ALL)
    @GetMapping("/api/short-link/admin/v1/super/stats/site")
    fun siteStats(
        @RequestParam("startDate") startDate: String, @RequestParam("endDate") endDate: String
    ): Result<SiteStatsVO> = Results.success(siteStatsService.siteStats(startDate, endDate))

    /** 任意分组的统计 */
    @RequirePermission(Permission.LINK_READ_ALL)
    @GetMapping("/api/short-link/admin/v1/super/stats/group")
    fun groupStats(req: GroupStatsReqDTO): Result<LinkStatsVO> =
        Results.success(siteStatsService.groupStats(req))

    /** 任意分组的访问记录 */
    @RequirePermission(Permission.LINK_READ_ALL)
    @GetMapping("/api/short-link/admin/v1/super/stats/group/access-record")
    fun groupAccessRecords(req: GroupStatsAccessRecordReqDTO): Result<IPage<LinkStatsAccessRecordVO>> =
        Results.success(siteStatsService.groupAccessRecords(req))

    /** 任意短链接的统计 */
    @RequirePermission(Permission.LINK_READ_ALL)
    @GetMapping("/api/short-link/admin/v1/super/stats/link")
    fun linkStats(req: LinkStatsReqDTO): Result<LinkStatsVO> =
        Results.success(siteStatsService.linkStats(req))

    /** 任意短链接的访问记录 */
    @RequirePermission(Permission.LINK_READ_ALL)
    @GetMapping("/api/short-link/admin/v1/super/stats/link/access-record")
    fun linkAccessRecords(req: LinkStatsAccessRecordReqDTO): Result<IPage<LinkStatsAccessRecordVO>> =
        Results.success(siteStatsService.linkAccessRecords(req))
}
