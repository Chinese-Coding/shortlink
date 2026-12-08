package dev.haotangyuan.shortlink.service.impl

import dev.haotangyuan.shortlink.common.biz.user.UserContext
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.SESSION_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.USER_LOGIN_KEY
import dev.haotangyuan.shortlink.common.convention.exception.ClientException
import dev.haotangyuan.shortlink.dao.entity.UserDO
import dev.haotangyuan.shortlink.dao.mapper.GroupMapper
import dev.haotangyuan.shortlink.dao.mapper.UserMapper
import dev.haotangyuan.shortlink.dto.req.UserUpdateReqDTO
import dev.haotangyuan.shortlink.service.GroupService
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import dev.haotangyuan.shortlink.testsupport.MybatisPlusTestSupport
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.redisson.api.RBloomFilter
import org.redisson.api.RedissonClient
import org.springframework.data.redis.core.HashOperations
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.ValueOperations
import org.springframework.test.util.ReflectionTestUtils

class UserServiceImplTest {

    init {
        MybatisPlusTestSupport.initTableInfo()
    }

    @AfterEach
    fun clearUserContext() {
        UserContext.removeUser()
    }

    @Suppress("UNCHECKED_CAST")
    private fun mockBloomFilter(): RBloomFilter<String> = mock(RBloomFilter::class.java) as RBloomFilter<String>

    @Test
    @Suppress("UNCHECKED_CAST")
    fun logoutRemovesSessionAndReusableTokenIndex() {
        val bloomFilter = mockBloomFilter()
        val redissonClient = mock(RedissonClient::class.java)
        val stringRedisTemplate = mock(StringRedisTemplate::class.java)
        val groupService = mock(GroupService::class.java)
        val groupMapper = mock(GroupMapper::class.java)
        val hashOperations = mock(HashOperations::class.java) as HashOperations<String, Any, Any>
        val valueOperations = mock(ValueOperations::class.java) as ValueOperations<String, String>
        `when`(stringRedisTemplate.opsForHash<Any, Any>()).thenReturn(hashOperations)
        `when`(stringRedisTemplate.opsForValue()).thenReturn(valueOperations)
        `when`(valueOperations.get(String.format(SESSION_KEY, "session-token"))).thenReturn("alice")
        val service = UserServiceImpl(
            bloomFilter,
            redissonClient,
            stringRedisTemplate,
            groupService,
            groupMapper,
        )

        service.logout("alice", "session-token")

        verify(stringRedisTemplate).delete(String.format(SESSION_KEY, "session-token"))
        verify(hashOperations).delete(USER_LOGIN_KEY + "alice", "session-token")
    }

    @Test
    @Suppress("UNCHECKED_CAST")
    fun logoutRejectsAMismatchedUsername() {
        val stringRedisTemplate = mock(StringRedisTemplate::class.java)
        val valueOperations = mock(ValueOperations::class.java) as ValueOperations<String, String>
        `when`(stringRedisTemplate.opsForValue()).thenReturn(valueOperations)
        `when`(valueOperations.get(String.format(SESSION_KEY, "session-token"))).thenReturn("alice")
        val service = UserServiceImpl(
            mockBloomFilter(),
            mock(RedissonClient::class.java),
            stringRedisTemplate,
            mock(GroupService::class.java),
            mock(GroupMapper::class.java),
        )

        assertThrows(ClientException::class.java) { service.logout("bob", "session-token") }

        verify(stringRedisTemplate, never()).delete(String.format(SESSION_KEY, "session-token"))
    }

    @Test
    fun bloomFilterPositiveIsVerifiedAgainstTheDatabase() {
        val bloomFilter = mockBloomFilter()
        val userMapper = mock(UserMapper::class.java)
        `when`(bloomFilter.contains("alice")).thenReturn(true)
        `when`(userMapper.selectCount(any())).thenReturn(0L)
        val service = UserServiceImpl(
            bloomFilter,
            mock(RedissonClient::class.java),
            mock(StringRedisTemplate::class.java),
            mock(GroupService::class.java),
            mock(GroupMapper::class.java),
        )
        ReflectionTestUtils.setField(service, "baseMapper", userMapper)

        assertEquals(false, service.existsByUsername("alice"))

        `when`(userMapper.selectCount(any())).thenReturn(1L)
        assertEquals(true, service.existsByUsername("alice"))
    }

    @Test
    fun userProfileIsRestrictedToTheCurrentUser() {
        val userMapper = mock(UserMapper::class.java)
        val service = UserServiceImpl(
            mockBloomFilter(),
            mock(RedissonClient::class.java),
            mock(StringRedisTemplate::class.java),
            mock(GroupService::class.java),
            mock(GroupMapper::class.java),
        )
        ReflectionTestUtils.setField(service, "baseMapper", userMapper)
        UserContext.setUsername("alice")

        assertThrows(ClientException::class.java) { service.getByUsername("bob") }

        verify(userMapper, never()).selectOne(any())
    }

    @Test
    fun currentUserCanReadTheirProfile() {
        val userMapper = mock(UserMapper::class.java)
        val userDO = UserDO()
        userDO.username = "alice"
        `when`(userMapper.selectOne(any())).thenReturn(userDO)
        val service = UserServiceImpl(
            mockBloomFilter(),
            mock(RedissonClient::class.java),
            mock(StringRedisTemplate::class.java),
            mock(GroupService::class.java),
            mock(GroupMapper::class.java),
        )
        ReflectionTestUtils.setField(service, "baseMapper", userMapper)
        UserContext.setUsername("alice")

        val user = service.getByUsername("alice")

        assertTrue("alice" == user.username)
    }

    @Test
    fun profileExposesRoleAndPermissionsAndTreatsUnknownRoleAsUser() {
        val userMapper = mock(UserMapper::class.java)
        val service = UserServiceImpl(
            mockBloomFilter(),
            mock(RedissonClient::class.java),
            mock(StringRedisTemplate::class.java),
            mock(GroupService::class.java),
            mock(GroupMapper::class.java),
        )
        ReflectionTestUtils.setField(service, "baseMapper", userMapper)
        UserContext.setUsername("alice")

        val admin = UserDO()
        admin.username = "alice"
        admin.role = "SUPER_ADMIN"
        `when`(userMapper.selectOne(any())).thenReturn(admin)
        val adminVO = service.getByUsername("alice")
        assertTrue(adminVO.role == "SUPER_ADMIN")
        assertTrue("user:disable" in adminVO.permissions)
        assertTrue("own-link:manage" !in adminVO.permissions)

        val dirty = UserDO()
        dirty.username = "alice"
        dirty.role = "ROOT"
        `when`(userMapper.selectOne(any())).thenReturn(dirty)
        val dirtyVO = service.getByUsername("alice")
        assertTrue(dirtyVO.role == "USER")
        assertTrue(dirtyVO.permissions == listOf("own-link:manage"))
    }

    @Test
    fun updateDoesNotPersistAMaskedPhoneNumber() {
        val userMapper = mock(UserMapper::class.java)
        val service = UserServiceImpl(
            mockBloomFilter(),
            mock(RedissonClient::class.java),
            mock(StringRedisTemplate::class.java),
            mock(GroupService::class.java),
            mock(GroupMapper::class.java),
        )
        ReflectionTestUtils.setField(service, "baseMapper", userMapper)
        `when`(userMapper.update(any(), any())).thenReturn(1)
        val request = UserUpdateReqDTO()
        request.username = "alice"
        request.phone = "139****0001"
        UserContext.setUsername("alice")

        service.updateByUsername(request)

        val userCaptor = ArgumentCaptor.forClass(UserDO::class.java)
        verify(userMapper).update(userCaptor.capture(), any())
        assertNull(userCaptor.value.phone)
    }
}
