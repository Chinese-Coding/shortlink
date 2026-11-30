package dev.haotangyuan.shortlink.service.impl

import cn.hutool.core.bean.BeanUtil
import cn.hutool.core.collection.CollUtil
import cn.hutool.core.util.StrUtil
import com.baomidou.mybatisplus.extension.kotlin.KtQueryWrapper
import com.baomidou.mybatisplus.extension.kotlin.KtUpdateWrapper
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl
import dev.haotangyuan.shortlink.common.biz.user.UserContext
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.LOCK_GROUP_CREATE_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.USER_GIDS_KEY
import dev.haotangyuan.shortlink.common.convention.exception.ClientException
import dev.haotangyuan.shortlink.dao.entity.GroupDO
import dev.haotangyuan.shortlink.dao.mapper.GroupMapper
import dev.haotangyuan.shortlink.dto.req.GroupSortReqDTO
import dev.haotangyuan.shortlink.dto.req.GroupUpdateReqDTO
import dev.haotangyuan.shortlink.service.GroupService
import dev.haotangyuan.shortlink.service.LinkService
import dev.haotangyuan.shortlink.toolkit.RandomGenerator
import dev.haotangyuan.shortlink.vo.GroupVO
import org.redisson.api.RedissonClient
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.types.Expiration
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.concurrent.TimeUnit

/**
 * 短链接分组接口实现层
 *
 * @author: haotangyuan
 */
@Service
class GroupServiceImpl(
    private val linkService: LinkService,
    private val redissonClient: RedissonClient,
    private val stringRedisTemplate: StringRedisTemplate,
) : ServiceImpl<GroupMapper, GroupDO>(), GroupService {

    @field:Value("\${short-link.group.max-num}")
    private var groupMaxNum: Int = 0

    @field:Value("\${short-link.session-ttl-minutes:30}")
    private var sessionTtlMinutes: Int = 0

    override fun saveGroup(groupName: String?) {
        saveGroup(UserContext.getUsername() ?: throw ClientException("用户未登录"), groupName)
    }

    override fun saveGroup(username: String, groupName: String?) {
        val normalizedName = validateGroupName(groupName)
        val lock = redissonClient.getLock(String.format(LOCK_GROUP_CREATE_KEY, username))
        lock.lock()
        try {
            val queryWrapper = KtQueryWrapper(GroupDO::class.java)
                .eq(GroupDO::username, username)
                .eq(GroupDO::delFlag, 0)
            val groupDOList: List<GroupDO> = baseMapper.selectList(queryWrapper)
            if (CollUtil.isNotEmpty(groupDOList) && groupDOList.size >= groupMaxNum) {
                throw ClientException(String.format("已超出最大分组数：%d", groupMaxNum))
            }
            var gid: String
            do {
                gid = RandomGenerator.generateRandom()
            } while (hasGid(username, gid))
            val groupDO = GroupDO.builder()
                .gid(gid)
                .sortOrder(0)
                .username(username)
                .name(normalizedName)
                .build()
            if (baseMapper.insert(groupDO) < 1) {
                throw ClientException("创建分组失败")
            }
            // 维护正向索引集合：user_gids
            try {
                val key = String.format(USER_GIDS_KEY, username)
                stringRedisTemplate.opsForSet().add(key, gid)
                stringRedisTemplate.expire(key, Expiration.from(sessionTtlMinutes.toLong(), TimeUnit.MINUTES))
            } catch (e: Exception) {
                logger.error("Maintain user_gids on create error, username={}, gid={}", username, gid, e)
            }
        } finally {
            lock.unlock()
        }
    }

    private fun hasGid(username: String, gid: String): Boolean {
        val queryWrapper = KtQueryWrapper(GroupDO::class.java)
            .eq(GroupDO::gid, gid)
            .eq(GroupDO::username, username)
        val hasGroupFlag = baseMapper.selectOne(queryWrapper)
        return hasGroupFlag != null
    }

    override fun updateGroup(groupUpdateReqDTO: GroupUpdateReqDTO) {
        val normalizedName = validateGroupName(groupUpdateReqDTO.name)
        val updateWrapper = KtUpdateWrapper(GroupDO::class.java)
            .eq(GroupDO::delFlag, 0)
            .eq(GroupDO::username, UserContext.getUsername())
            .eq(GroupDO::gid, groupUpdateReqDTO.gid)
        val groupDO = GroupDO()
        groupDO.name = normalizedName
        if (baseMapper.update(groupDO, updateWrapper) < 1) {
            throw ClientException("分组不存在")
        }
    }

    @Transactional(rollbackFor = [Exception::class])
    override fun deleteGroup(gid: String) {
        val groupLinkCounts = linkService.listGroupLinkCount(listOf(gid))
        val hasLinks = groupLinkCounts.any { each ->
            val linkCount = each.linkCount
            linkCount != null && linkCount > 0
        }
        if (hasLinks) {
            throw ClientException("请先移动或删除分组内的短链接")
        }
        val updateWrapper = KtUpdateWrapper(GroupDO::class.java)
            .eq(GroupDO::delFlag, 0)
            .eq(GroupDO::username, UserContext.getUsername())
            .eq(GroupDO::gid, gid)
        val groupDO = GroupDO()
        groupDO.delFlag = 1
        if (baseMapper.update(groupDO, updateWrapper) < 1) {
            throw ClientException("分组不存在")
        }
        try {
            val key = String.format(USER_GIDS_KEY, UserContext.getUsername())
            stringRedisTemplate.opsForSet().remove(key, gid)
        } catch (e: Exception) {
            logger.error("Maintain user_gids on delete error, username={}, gid={}", UserContext.getUsername(), gid, e)
        }
    }

    @Transactional(rollbackFor = [Exception::class])
    override fun sortGroup(groupSortReqDTOs: MutableList<GroupSortReqDTO>) {
        if (groupSortReqDTOs.size > groupMaxNum) {
            throw ClientException("分组排序参数不正确")
        }
        groupSortReqDTOs.forEach { groupSortReqDTO ->
            val groupDO = GroupDO.builder()
                .sortOrder(groupSortReqDTO.sortOrder)
                .build()
            val updateWrapper = KtUpdateWrapper(GroupDO::class.java)
                .eq(GroupDO::delFlag, 0)
                .eq(GroupDO::username, UserContext.getUsername())
                .eq(GroupDO::gid, groupSortReqDTO.gid)
            if (baseMapper.update(groupDO, updateWrapper) < 1) {
                throw ClientException("分组不存在")
            }
        }
    }

    override fun listGroup(): List<GroupVO> {
        val queryWrapper = KtQueryWrapper(GroupDO::class.java)
            .eq(GroupDO::delFlag, 0)
            .eq(GroupDO::username, UserContext.getUsername())
            .orderByDesc(GroupDO::sortOrder)
            .orderByDesc(GroupDO::updateTime)
        val groupDOList: List<GroupDO> = baseMapper.selectList(queryWrapper)
        val listResult = linkService.listGroupLinkCount(groupDOList.mapNotNull { it.gid })
        val groupRespDTOList: List<GroupVO> = BeanUtil.copyToList(groupDOList, GroupVO::class.java)
        val countMap = listResult.associateBy { it.gid }
        groupRespDTOList.forEach { each ->
            val count = countMap[each.gid]
            each.linkCount = if (count == null) 0 else count.linkCount
            each.totalPv = count?.totalPv ?: 0L
            each.todayPv = count?.todayPv ?: 0L
        }
        return groupRespDTOList
    }

    private fun validateGroupName(groupName: String?): String {
        val normalizedName = StrUtil.trim(groupName)
        if (StrUtil.isBlank(normalizedName) || normalizedName.length > 64) {
            throw ClientException("分组名称长度应为 1-64 个字符")
        }
        return normalizedName
    }

    private companion object {
        private val logger: Logger = LoggerFactory.getLogger(GroupServiceImpl::class.java)
    }
}
