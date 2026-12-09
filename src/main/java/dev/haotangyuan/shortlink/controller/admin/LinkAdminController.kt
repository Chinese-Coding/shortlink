package dev.haotangyuan.shortlink.controller.admin

import com.baomidou.mybatisplus.core.metadata.IPage
import dev.haotangyuan.shortlink.common.biz.user.Permission
import dev.haotangyuan.shortlink.common.biz.user.RequirePermission
import dev.haotangyuan.shortlink.common.convention.result.Result
import dev.haotangyuan.shortlink.common.convention.result.Results
import dev.haotangyuan.shortlink.dto.req.LinkBatchCreateReqDTO
import dev.haotangyuan.shortlink.dto.req.LinkCreateReqDTO
import dev.haotangyuan.shortlink.dto.req.LinkPageReqDTO
import dev.haotangyuan.shortlink.dto.req.LinkUpdateReqDTO
import dev.haotangyuan.shortlink.vo.LinkBatchCreateVO
import dev.haotangyuan.shortlink.vo.LinkCreateVO
import dev.haotangyuan.shortlink.vo.LinkPageVO
import dev.haotangyuan.shortlink.service.LinkService
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController

/**
 * 短链接控制层
 *
 * @author haotangyuan
 */
@RestController
class LinkAdminController(private val linkService: LinkService) {

    /**
     * 创建短链接
     *
     * @param linkCreateReqDTO 短链接创建请求参数
     * @return Result
     */
    @RequirePermission(Permission.OWN_LINK_MANAGE)
    @PostMapping("/api/short-link/admin/v1/create")
    fun createLink(@RequestBody linkCreateReqDTO: LinkCreateReqDTO): Result<LinkCreateVO> =
        Results.success(linkService.createLink(linkCreateReqDTO))

    /**
     * 批量创建短链接
     */
    @RequirePermission(Permission.OWN_LINK_MANAGE)
    @PostMapping("/api/short-link/admin/v1/create/batch")
    fun batchCreateShortLink(
        @RequestBody linkBatchCreateReqDTO: LinkBatchCreateReqDTO,
    ): Result<LinkBatchCreateVO> =
        Results.success(linkService.batchCreateLink(linkBatchCreateReqDTO))

    /**
     * 修改短链接
     *
     * @param linkUpdateReqDTO 短链接更新请求参数
     * @return Result<Void>
     */
    @RequirePermission(Permission.OWN_LINK_MANAGE)
    @PostMapping("/api/short-link/admin/v1/update")
    fun updateLink(@RequestBody linkUpdateReqDTO: LinkUpdateReqDTO): Result<Void> {
        linkService.updateLink(linkUpdateReqDTO)
        return Results.success()
    }

    /**
     * 短链接分页查询
     *
     * @param linkPageReqDTO 分页请求参数
     * @return Result<IPage<LinkPageVO>>
     */
    @GetMapping("/api/short-link/admin/v1/page")
    fun pageLink(linkPageReqDTO: LinkPageReqDTO): Result<IPage<LinkPageVO>> =
        Results.success(linkService.pageLink(linkPageReqDTO))
}
