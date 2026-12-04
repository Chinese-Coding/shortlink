package dev.haotangyuan.shortlink.service.impl

import dev.haotangyuan.shortlink.common.biz.user.UserContext
import dev.haotangyuan.shortlink.common.convention.exception.ClientException
import dev.haotangyuan.shortlink.dao.entity.GroupDO
import dev.haotangyuan.shortlink.dao.mapper.GroupMapper
import dev.haotangyuan.shortlink.service.LinkService
import dev.haotangyuan.shortlink.vo.GroupLinkCountQueryVO
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import dev.haotangyuan.shortlink.testsupport.MybatisPlusTestSupport
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.redisson.api.RedissonClient
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.test.util.ReflectionTestUtils

class GroupServiceImplTest {

    init {
        MybatisPlusTestSupport.initTableInfo()
    }

    @AfterEach
    fun clearUserContext() {
        UserContext.removeUser()
    }

    @Test
    fun emptyGroupsHaveZeroLinks() {
        val groupMapper = mock(GroupMapper::class.java)
        val linkService = mock(LinkService::class.java)
        val service = GroupServiceImpl(
            linkService,
            mock(RedissonClient::class.java),
            mock(StringRedisTemplate::class.java),
        )
        ReflectionTestUtils.setField(service, "baseMapper", groupMapper)
        `when`(groupMapper.selectList(any())).thenReturn(
            listOf(GroupDO(
                gid = "group-1",
                name = "Empty",
                username = "alice",
            ))
        )
        `when`(linkService.listGroupLinkCount(listOf("group-1"))).thenReturn(emptyList())
        UserContext.setUsername("alice")

        val groups = service.listGroup()

        assertEquals(0, groups.first().linkCount)
    }

    @Test
    fun groupWithLinksCannotBeDeleted() {
        val groupMapper = mock(GroupMapper::class.java)
        val linkService = mock(LinkService::class.java)
        val service = GroupServiceImpl(
            linkService,
            mock(RedissonClient::class.java),
            mock(StringRedisTemplate::class.java),
        )
        ReflectionTestUtils.setField(service, "baseMapper", groupMapper)
        val count = GroupLinkCountQueryVO()
        count.gid = "group-1"
        count.linkCount = 1
        `when`(linkService.listGroupLinkCount(listOf("group-1"))).thenReturn(listOf(count))
        UserContext.setUsername("alice")

        assertThrows(ClientException::class.java) { service.deleteGroup("group-1") }

        verify(groupMapper, never()).update(any(), any())
    }
}
