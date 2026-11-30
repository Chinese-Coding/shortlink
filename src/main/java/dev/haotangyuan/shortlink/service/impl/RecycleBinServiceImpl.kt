package dev.haotangyuan.shortlink.service.impl

import cn.hutool.core.bean.BeanUtil
import com.baomidou.mybatisplus.core.metadata.IPage
import com.baomidou.mybatisplus.extension.kotlin.KtQueryWrapper
import com.baomidou.mybatisplus.extension.kotlin.KtUpdateWrapper
import com.baomidou.mybatisplus.extension.plugins.pagination.Page
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl
import dev.haotangyuan.shortlink.common.biz.user.GroupOwnershipVerifier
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
import org.springframework.stereotype.Service

@Service
class RecycleBinServiceImpl(
    private val stringRedisTemplate: StringRedisTemplate,
    private val groupOwnershipService: GroupOwnershipVerifier,
) : ServiceImpl<LinkMapper, LinkDO>(), RecycleBinService {

    override fun saveRecycledBin(recycleBinSaveReqDTO: RecycleBinSaveReqDTO) {
        groupOwnershipService.assertOwnedByCurrentUser(recycleBinSaveReqDTO.gid.orEmpty())
        val updateWrapper = KtUpdateWrapper(LinkDO::class.java)
            .eq(LinkDO::fullShortUrl, recycleBinSaveReqDTO.fullShortUrl)
            .eq(LinkDO::gid, recycleBinSaveReqDTO.gid)
            .eq(LinkDO::enableStatus, 0)
            .eq(LinkDO::delFlag, 0)
        val linkDO = LinkDO.builder()
            .enableStatus(1)
            .delTime(System.currentTimeMillis())
            .build()
        if (baseMapper.update(linkDO, updateWrapper) < 1) {
            throw ClientException("短链接记录不存在")
        }
        deleteCache(String.format(GOTO_SHORT_LINK_KEY, recycleBinSaveReqDTO.fullShortUrl))
    }

    override fun pageRecycleBinLink(recycleBinLinkPageReqDTO: RecycleBinLinkPageReqDTO): IPage<LinkPageVO> {
        val gidList = recycleBinLinkPageReqDTO.gidList ?: throw ClientException("分组标识为空")
        groupOwnershipService.assertAllOwnedByCurrentUser(gidList)
        val queryWrapper = KtQueryWrapper(LinkDO::class.java)
            .eq(LinkDO::delFlag, 0)
            .`in`(LinkDO::gid, gidList)
            .eq(LinkDO::enableStatus, 1)
            .orderByDesc(LinkDO::updateTime)
        val page = Page<LinkDO>(recycleBinLinkPageReqDTO.current, recycleBinLinkPageReqDTO.size)
        val resultPage = baseMapper.selectPage(page, queryWrapper)
        return resultPage.convert { each ->
            val bean = BeanUtil.toBean(each, LinkPageVO::class.java)
            bean.domain = "http://" + bean.domain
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
        val linkDO = LinkDO.builder()
            .enableStatus(0)
            .build()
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
        val delLinkDO = LinkDO.builder()
            .delTime(System.currentTimeMillis())
            .build()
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
