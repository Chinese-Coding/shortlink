package dev.haotangyuan.shortlink.service.impl

import com.baomidou.mybatisplus.extension.plugins.pagination.Page

import com.github.benmanes.caffeine.cache.Caffeine
import dev.haotangyuan.shortlink.common.biz.user.UserContext
import dev.haotangyuan.shortlink.common.config.RedirectCacheEntry
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.API_TOKEN_HASH_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.BANNED_GID_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.GOTO_SHORT_LINK_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.SESSION_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.USER_LOGIN_KEY
import dev.haotangyuan.shortlink.common.convention.exception.ClientException
import dev.haotangyuan.shortlink.dao.entity.AdminAuditLogDO
import dev.haotangyuan.shortlink.dao.entity.GroupDO
import dev.haotangyuan.shortlink.dao.entity.LinkDO
import dev.haotangyuan.shortlink.dao.entity.LinkGotoDO
import dev.haotangyuan.shortlink.dao.entity.TokenDO
import dev.haotangyuan.shortlink.dao.entity.UserDO
import dev.haotangyuan.shortlink.dao.mapper.AdminAuditLogMapper
import dev.haotangyuan.shortlink.dao.mapper.GroupMapper
import dev.haotangyuan.shortlink.dao.mapper.LinkGotoMapper
import dev.haotangyuan.shortlink.dao.mapper.LinkMapper
import dev.haotangyuan.shortlink.dao.mapper.TokenMapper
import dev.haotangyuan.shortlink.dao.mapper.UserMapper
import dev.haotangyuan.shortlink.dto.req.AdminLinkPageReqDTO
import dev.haotangyuan.shortlink.dto.req.AdminLinkTakedownReqDTO
import dev.haotangyuan.shortlink.dto.req.AdminPasswordResetReqDTO
import dev.haotangyuan.shortlink.testsupport.MybatisPlusTestSupport
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.data.redis.core.HashOperations
import org.springframework.data.redis.core.SetOperations
import org.springframework.data.redis.core.StringRedisTemplate

class SuperAdminServiceImplTest {

    init {
        MybatisPlusTestSupport.initTableInfo()
    }

    private val userMapper = mock(UserMapper::class.java)
    private val groupMapper = mock(GroupMapper::class.java)
    private val linkMapper = mock(LinkMapper::class.java)
    private val linkGotoMapper = mock(LinkGotoMapper::class.java)
    private val tokenMapper = mock(TokenMapper::class.java)
    private val auditLogMapper = mock(AdminAuditLogMapper::class.java)
    private val redis = mock(StringRedisTemplate::class.java)
    private val redirectCache = Caffeine.newBuilder().build<String, RedirectCacheEntry>()

    private fun entry(url: String) = RedirectCacheEntry(url, System.currentTimeMillis() + 60_000L)
    private val service = SuperAdminServiceImpl(
        userMapper, groupMapper, linkMapper, linkGotoMapper, tokenMapper, auditLogMapper, redis, redirectCache,
    )

    @Suppress("UNCHECKED_CAST")
    private val hashOps = mock(HashOperations::class.java) as HashOperations<String, Any, Any>

    @Suppress("UNCHECKED_CAST")
    private val setOps = mock(SetOperations::class.java) as SetOperations<String, String>

    init {
        `when`(redis.opsForHash<Any, Any>()).thenReturn(hashOps)
        `when`(redis.opsForSet()).thenReturn(setOps)
        UserContext.setUsername("root")
    }

    @AfterEach
    fun clearUserContext() {
        UserContext.removeUser()
    }

    private fun userWithRole(role: String) = UserDO().apply {
        username = "alice"
        this.role = role
        status = 0
    }

    private fun lastAudit(): AdminAuditLogDO {
        val captor = ArgumentCaptor.forClass(AdminAuditLogDO::class.java)
        verify(auditLogMapper).insert(captor.capture())
        return captor.value
    }

    @Test
    fun disableUserRevokesSessionsAndApiTokensAndWritesAudit() {
        `when`(userMapper.selectOne(any())).thenReturn(userWithRole("USER"))
        `when`(hashOps.keys(USER_LOGIN_KEY + "alice")).thenReturn(setOf<Any>("t1", "t2"))
        `when`(tokenMapper.selectList(any())).thenReturn(listOf(TokenDO(tokenHash = "h1")))

        service.disableUser("alice")

        val entity = ArgumentCaptor.forClass(UserDO::class.java)
        verify(userMapper).update(entity.capture(), any())
        assertEquals(1, entity.value.status)
        verify(redis).delete(String.format(SESSION_KEY, "t1"))
        verify(redis).delete(String.format(SESSION_KEY, "t2"))
        verify(redis).delete(USER_LOGIN_KEY + "alice")
        verify(redis).delete(String.format(API_TOKEN_HASH_KEY, "h1"))
        val audit = lastAudit()
        assertEquals("USER_DISABLE", audit.action)
        assertEquals("root", audit.operatorName)
        assertEquals("alice", audit.target)
    }

    @Test
    fun disableUserRefusesToTouchASuperAdmin() {
        `when`(userMapper.selectOne(any())).thenReturn(userWithRole("SUPER_ADMIN"))

        assertThrows(ClientException::class.java) { service.disableUser("alice") }

        verify(userMapper, never()).update(any(), any())
        verify(auditLogMapper, never()).insert(any<AdminAuditLogDO>())
    }

    @Test
    fun disableUserKeepsTheDatabaseStatusWhenRedisCleanupFailsSoItCanBeRetried() {
        `when`(userMapper.selectOne(any())).thenReturn(userWithRole("USER"))
        `when`(hashOps.keys(USER_LOGIN_KEY + "alice")).thenReturn(setOf<Any>("t1"))
        `when`(redis.delete(String.format(SESSION_KEY, "t1"))).thenThrow(IllegalStateException("redis down"))

        assertThrows(ClientException::class.java) { service.disableUser("alice") }

        // 状态已经提交，用户无法再登录；管理员重试同一个操作即可补做清理
        verify(userMapper).update(any(), any())
    }

    @Test
    fun disableUserBansAllGroupsAndEvictsRedirectCachesOfUnexpiredLinks() {
        `when`(userMapper.selectOne(any())).thenReturn(userWithRole("USER"))
        `when`(groupMapper.selectList(any())).thenReturn(listOf(GroupDO(gid = "g1"), GroupDO(gid = "g2")))
        `when`(linkMapper.selectList(any())).thenReturn(
            listOf(LinkDO(fullShortUrl = "s/a"), LinkDO(fullShortUrl = "s/b"))
        )
        redirectCache.put("s/a", entry("http://evil.test"))
        redirectCache.put("s/other", entry("http://ok.test"))

        service.disableUser("alice")

        verify(setOps).add(BANNED_GID_KEY, "g1", "g2")
        verify(redis).delete(listOf(String.format(GOTO_SHORT_LINK_KEY, "s/a"), String.format(GOTO_SHORT_LINK_KEY, "s/b")))
        assertNull(redirectCache.getIfPresent("s/a"))
        // 不属于该用户的缓存不受影响
        assertEquals("http://ok.test", redirectCache.getIfPresent("s/other")?.originUrl)
        // 链接状态不改，解封时无需恢复
        verify(linkMapper, never()).update(any<LinkDO>(), any())
    }

    @Test
    fun disableUserFailsForRetryWhenBanListCannotBeWritten() {
        `when`(userMapper.selectOne(any())).thenReturn(userWithRole("USER"))
        `when`(groupMapper.selectList(any())).thenReturn(listOf(GroupDO(gid = "g1")))
        `when`(setOps.add(BANNED_GID_KEY, "g1")).thenThrow(IllegalStateException("redis down"))

        assertThrows(ClientException::class.java) { service.disableUser("alice") }
    }

    @Test
    fun enableUserRemovesItsGroupsFromTheBanList() {
        `when`(userMapper.selectOne(any())).thenReturn(userWithRole("USER"))
        `when`(groupMapper.selectList(any())).thenReturn(listOf(GroupDO(gid = "g1"), GroupDO(gid = "g2")))

        service.enableUser("alice")

        verify(setOps).remove(BANNED_GID_KEY, "g1", "g2")
    }

    @Test
    fun resetPasswordRejectsShortPasswordsAndNeverStoresThePlaintext() {
        `when`(userMapper.selectOne(any())).thenReturn(userWithRole("USER"))
        val tooShort = AdminPasswordResetReqDTO().apply { newPassword = "short" }
        assertThrows(ClientException::class.java) { service.resetPassword("alice", tooShort) }
        verify(userMapper, never()).update(any(), any())

        service.resetPassword("alice", AdminPasswordResetReqDTO().apply { newPassword = "a-long-enough-password" })

        val entity = ArgumentCaptor.forClass(UserDO::class.java)
        verify(userMapper).update(entity.capture(), any())
        assertEquals(true, entity.value.password?.startsWith("$2"))
        // 重置后旧会话必须失效
        verify(redis).delete(USER_LOGIN_KEY + "alice")
        assertNull(lastAudit().detail)
    }

    private val url = "http://short.test/abc123"

    private fun takedownReq() = AdminLinkTakedownReqDTO().apply {
        fullShortUrl = url
        reason = "涉嫌钓鱼"
    }

    @Test
    fun takedownLinkEvictsRedisAndLocalCaches() {
        `when`(linkGotoMapper.selectOne(any())).thenReturn(LinkGotoDO(gid = "g1", fullShortUrl = url))
        `when`(linkMapper.update(any<LinkDO>(), any())).thenReturn(1)
        redirectCache.put(url, entry("http://evil.test"))

        service.takedownLink(takedownReq())

        val entity = ArgumentCaptor.forClass(LinkDO::class.java)
        verify(linkMapper).update(entity.capture(), any())
        assertEquals(2, entity.value.enableStatus)
        verify(redis).delete(String.format(GOTO_SHORT_LINK_KEY, url))
        assertNull(redirectCache.getIfPresent(url))
        val audit = lastAudit()
        assertEquals("LINK_TAKEDOWN", audit.action)
        assertEquals("涉嫌钓鱼", audit.detail)
    }

    @Test
    fun takedownLinkCanBeRetriedWhenAlreadyTakenDown() {
        `when`(linkGotoMapper.selectOne(any())).thenReturn(LinkGotoDO(gid = "g1", fullShortUrl = url))
        `when`(linkMapper.update(any<LinkDO>(), any())).thenReturn(0)
        `when`(linkMapper.selectCount(any())).thenReturn(1L)

        service.takedownLink(takedownReq())

        // 状态没变，但缓存仍然会被清理，补做上一次失败的清理
        verify(redis).delete(String.format(GOTO_SHORT_LINK_KEY, url))
    }

    @Test
    fun takedownLinkFailsAndTouchesNoCacheWhenTheLinkDoesNotExist() {
        `when`(linkGotoMapper.selectOne(any())).thenReturn(LinkGotoDO(gid = "g1", fullShortUrl = url))
        `when`(linkMapper.update(any<LinkDO>(), any())).thenReturn(0)
        `when`(linkMapper.selectCount(any())).thenReturn(0L)
        assertThrows(ClientException::class.java) { service.takedownLink(takedownReq()) }

        `when`(linkGotoMapper.selectOne(any())).thenReturn(null)
        assertThrows(ClientException::class.java) { service.takedownLink(takedownReq()) }

        verify(redis, never()).delete(String.format(GOTO_SHORT_LINK_KEY, url))
    }

    @Test
    fun restoreTakedownPutsTheLinkBackIntoTheOwnersRecycleBin() {
        `when`(linkGotoMapper.selectOne(any())).thenReturn(LinkGotoDO(gid = "g1", fullShortUrl = url))
        `when`(linkMapper.update(any<LinkDO>(), any())).thenReturn(1)

        service.restoreTakedownLink(takedownReq())

        val entity = ArgumentCaptor.forClass(LinkDO::class.java)
        verify(linkMapper).update(entity.capture(), any())
        // 回到回收站(1)，而不是直接启用(0)
        assertEquals(1, entity.value.enableStatus)
    }

    @Test
    fun pageLinksMarksLinksInBannedGroups() {
        `when`(groupMapper.selectList(any())).thenReturn(listOf(
            GroupDO().apply { gid = "g1" },
            GroupDO().apply { gid = "g2" },
        ))
        `when`(setOps.isMember(BANNED_GID_KEY, "g1", "g2")).thenReturn(mapOf<Any, Boolean>("g1" to true, "g2" to false))
        val page = Page<LinkDO>(1, 10)
        page.records = listOf(
            LinkDO(gid = "g1", fullShortUrl = "s/a", enableStatus = 0),
            LinkDO(gid = "g2", fullShortUrl = "s/b", enableStatus = 0),
        )
        `when`(linkMapper.selectPage(any(), any())).thenReturn(page)

        val records = service.pageLinks(AdminLinkPageReqDTO().apply { username = "alice" }).records

        assertEquals(listOf(true, false), records.map { it.banned })
    }

    @Test
    fun pageLinksRequiresExactlyOneOfUsernameAndGid() {
        assertThrows(ClientException::class.java) { service.pageLinks(AdminLinkPageReqDTO()) }
        assertThrows(ClientException::class.java) {
            service.pageLinks(AdminLinkPageReqDTO().apply {
                username = "alice"
                gid = "g1"
            })
        }
    }
}
