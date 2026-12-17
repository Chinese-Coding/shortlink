package dev.haotangyuan.shortlink.service.impl

import cn.hutool.core.bean.BeanUtil
import com.baomidou.mybatisplus.core.metadata.IPage
import com.baomidou.mybatisplus.extension.kotlin.KtQueryWrapper
import com.baomidou.mybatisplus.extension.kotlin.KtUpdateWrapper
import com.baomidou.mybatisplus.extension.plugins.pagination.Page
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl
import com.github.benmanes.caffeine.cache.Cache
import dev.haotangyuan.shortlink.common.biz.user.GroupOwnershipVerifier
import dev.haotangyuan.shortlink.common.config.RedirectCacheEntry
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.GOTO_IS_NULL_SHORT_LINK_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.GOTO_SHORT_LINK_KEY
import dev.haotangyuan.shortlink.common.convention.exception.ClientException
import dev.haotangyuan.shortlink.dao.entity.LinkDO
import dev.haotangyuan.shortlink.dao.mapper.LinkMapper
import dev.haotangyuan.shortlink.dto.req.RecycleBinLinkPageReqDTO
import dev.haotangyuan.shortlink.dto.req.RecycleBinRemoveReqDTO
import dev.haotangyuan.shortlink.dto.req.RecycleBinRestoreReqDTO
import dev.haotangyuan.shortlink.dto.req.RecycleBinSaveReqDTO
import dev.haotangyuan.shortlink.service.RecycleBinService
import dev.haotangyuan.shortlink.vo.LinkPageVO
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service

@Service
class RecycleBinServiceImpl(
    private val stringRedisTemplate: StringRedisTemplate,
    private val groupOwnershipService: GroupOwnershipVerifier,
    // 短链接跳转目标 URL 本地缓存，移入回收站时要清掉当前实例上的条目
    private val redirectCache: Cache<String, RedirectCacheEntry>,
) : ServiceImpl<LinkMapper, LinkDO>(), RecycleBinService {

    /** 返回给前端的短链接协议，与 LinkServiceImpl 一致 */
    @field:Value($$"${short-link.domain.scheme:http}")
    private var shortLinkScheme: String = "http"

    override fun saveRecycledBin(recycleBinSaveReqDTO: RecycleBinSaveReqDTO) {
        groupOwnershipService.assertOwnedByCurrentUser(recycleBinSaveReqDTO.gid.orEmpty())
        val updateWrapper = KtUpdateWrapper(LinkDO::class.java)
            .eq(LinkDO::fullShortUrl, recycleBinSaveReqDTO.fullShortUrl)
            .eq(LinkDO::gid, recycleBinSaveReqDTO.gid)
            .eq(LinkDO::enableStatus, 0)
            .eq(LinkDO::delFlag, 0)
        val linkDO = LinkDO(
            enableStatus = 1,
            delTime = System.currentTimeMillis(),
        )
        if (baseMapper.update(linkDO, updateWrapper) < 1) {
            throw ClientException("短链接记录不存在")
        }
        deleteCache(String.format(GOTO_SHORT_LINK_KEY, recycleBinSaveReqDTO.fullShortUrl))
        // 只删 Redis 不够：本地 Caffeine 里的条目还在，链接会继续跳转到空闲过期为止
        redirectCache.invalidate(recycleBinSaveReqDTO.fullShortUrl.orEmpty())
    }

    override fun pageRecycleBinLink(recycleBinLinkPageReqDTO: RecycleBinLinkPageReqDTO): IPage<LinkPageVO> {
        val gidList = recycleBinLinkPageReqDTO.gidList ?: throw ClientException("分组标识为空")
        groupOwnershipService.assertAllOwnedByCurrentUser(gidList)
        val queryWrapper = KtQueryWrapper(LinkDO::class.java)
            .eq(LinkDO::delFlag, 0)
            .`in`(LinkDO::gid, gidList)
            // 被管理员下架的链接也放在回收站里展示，让所有者知道发生了什么；
            // 恢复和删除只操作状态 1，所以下架的链接所有者仍然动不了
            .`in`(LinkDO::enableStatus, listOf(1, 2))
            .orderByDesc(LinkDO::updateTime)
        val page = Page<LinkDO>(recycleBinLinkPageReqDTO.current, recycleBinLinkPageReqDTO.size)
        val resultPage = baseMapper.selectPage(page, queryWrapper)
        return resultPage.convert { each ->
            val bean = BeanUtil.toBean(each, LinkPageVO::class.java)
            bean.domain = "$shortLinkScheme://" + bean.domain
            bean.todayPv = 0
            bean.todayUv = 0
            bean.todayUip = 0
            bean
        }
    }

    override fun restoreLink(recycleBinRestoreReqDTO: RecycleBinRestoreReqDTO) {
        groupOwnershipService.assertOwnedByCurrentUser(recycleBinRestoreReqDTO.gid.orEmpty())
        val updateWrapper = KtUpdateWrapper(LinkDO::class.java)
            .eq(LinkDO::fullShortUrl, recycleBinRestoreReqDTO.fullShortUrl)
            .eq(LinkDO::gid, recycleBinRestoreReqDTO.gid)
            .eq(LinkDO::enableStatus, 1)
            .eq(LinkDO::delFlag, 0)
        val linkDO = LinkDO(
            enableStatus = 0,
        )
        if (baseMapper.update(linkDO, updateWrapper) < 1) {
            throw ClientException("短链接记录不存在")
        }
        deleteCache(String.format(GOTO_IS_NULL_SHORT_LINK_KEY, recycleBinRestoreReqDTO.fullShortUrl))
    }

    override fun removeLink(recycleBinRemoveReqDTO: RecycleBinRemoveReqDTO) {
        groupOwnershipService.assertOwnedByCurrentUser(recycleBinRemoveReqDTO.gid.orEmpty())
        val updateWrapper = KtUpdateWrapper(LinkDO::class.java)
            .eq(LinkDO::fullShortUrl, recycleBinRemoveReqDTO.fullShortUrl)
            .eq(LinkDO::gid, recycleBinRemoveReqDTO.gid)
            .eq(LinkDO::enableStatus, 1)
            .eq(LinkDO::delFlag, 0)
        val delLinkDO = LinkDO(
            delTime = System.currentTimeMillis(),
        )
        delLinkDO.delFlag = 1
        if (baseMapper.update(delLinkDO, updateWrapper) < 1) {
            throw ClientException("短链接记录不存在")
        }
    }

    private fun deleteCache(key: String) {
        try {
            stringRedisTemplate.delete(key)
        } catch (ex: Exception) {
            logger.warn("Delete short-link cache failed, key={}", key, ex)
        }
    }

    private companion object {
        private val logger: Logger = LoggerFactory.getLogger(RecycleBinServiceImpl::class.java)
    }
}
