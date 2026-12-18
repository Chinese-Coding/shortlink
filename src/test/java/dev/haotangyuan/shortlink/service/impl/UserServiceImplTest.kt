package dev.haotangyuan.shortlink.service.impl

import dev.haotangyuan.shortlink.common.biz.user.UserContext
import dev.haotangyuan.shortlink.common.bloom.RedisBloomFilter
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.SESSION_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.USER_LOGIN_KEY
import dev.haotangyuan.shortlink.common.convention.exception.ClientException
import dev.haotangyuan.shortlink.dao.entity.UserDO
import dev.haotangyuan.shortlink.dao.mapper.GroupMapper
import dev.haotangyuan.shortlink.dao.mapper.UserMapper
import dev.haotangyuan.shortlink.dto.req.UserRegisterReqDTO
import dev.haotangyuan.shortlink.dto.req.UserUpdateReqDTO
import dev.haotangyuan.shortlink.service.GroupService
import dev.haotangyuan.shortlink.service.MailCodeService
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import dev.haotangyuan.shortlink.testsupport.MybatisPlusTestSupport
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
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
    private fun mockBloomFilter(): RedisBloomFilter = mock(RedisBloomFilter::class.java)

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
            mock(MailCodeService::class.java),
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
            mock(MailCodeService::class.java),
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
            mock(MailCodeService::class.java),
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
            mock(MailCodeService::class.java),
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
            mock(MailCodeService::class.java),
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
            mock(MailCodeService::class.java),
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
            mock(MailCodeService::class.java),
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

    private fun registerRequest(mail: String?, code: String?): UserRegisterReqDTO = UserRegisterReqDTO().apply {
        username = "alice"
        password = "password123"
        this.mail = mail
        this.code = code
    }

    private fun serviceWithMailVerify(mailCodeService: MailCodeService): UserServiceImpl {
        // 布隆过滤器判断用户名不存在，注册流程直接走到邮箱校验
        val bloomFilter = mockBloomFilter()
        `when`(bloomFilter.contains("alice")).thenReturn(false)
        `when`(mailCodeService.isEnabled()).thenReturn(true)
        return UserServiceImpl(
            bloomFilter,
            mock(RedissonClient::class.java),
            mock(StringRedisTemplate::class.java),
            mock(GroupService::class.java),
            mailCodeService,
        )
    }

    @Test
    fun registerRequiresMailWhenMailVerifyEnabled() {
        val mailCodeService = mock(MailCodeService::class.java)
        val service = serviceWithMailVerify(mailCodeService)

        assertThrows(ClientException::class.java) { service.register(registerRequest(null, "123456")) }

        verify(mailCodeService, never()).verifyMailCode(anyString(), anyString())
    }

    @Test
    fun registerVerifiesCodeAgainstNormalizedMail() {
        val mailCodeService = mock(MailCodeService::class.java)
        val service = serviceWithMailVerify(mailCodeService)
        // 验证码错误时在加锁、入库之前就失败
        `when`(mailCodeService.verifyMailCode("alice@example.com", "000000"))
            .thenThrow(ClientException("邮箱验证码错误或已过期"))

        assertThrows(ClientException::class.java) {
            service.register(registerRequest(" Alice@Example.com ", "000000"))
        }

        verify(mailCodeService).isMailRegistered("alice@example.com")
        verify(mailCodeService).verifyMailCode("alice@example.com", "000000")
    }

    private fun updateServiceWithMailVerify(mailCodeService: MailCodeService, userMapper: UserMapper): UserServiceImpl {
        `when`(mailCodeService.isEnabled()).thenReturn(true)
        val service = UserServiceImpl(
            mockBloomFilter(),
            mock(RedissonClient::class.java),
            mock(StringRedisTemplate::class.java),
            mock(GroupService::class.java),
            mailCodeService,
        )
        ReflectionTestUtils.setField(service, "baseMapper", userMapper)
        `when`(userMapper.selectOne(any())).thenReturn(UserDO().apply { username = "alice"; mail = "alice@example.com" })
        `when`(userMapper.update(any(), any())).thenReturn(1)
        UserContext.setUsername("alice")
        return service
    }

    private fun updateRequest(mail: String?, code: String? = null): UserUpdateReqDTO = UserUpdateReqDTO().apply {
        username = "alice"
        this.mail = mail
        this.code = code
    }

    @Test
    fun updateWithUnchangedMailNeedsNoCode() {
        val mailCodeService = mock(MailCodeService::class.java)
        val userMapper = mock(UserMapper::class.java)
        val service = updateServiceWithMailVerify(mailCodeService, userMapper)

        service.updateByUsername(updateRequest(" ALICE@example.com "))

        verify(mailCodeService, never()).verifyMailCode(anyString(), anyString())
        val userCaptor = ArgumentCaptor.forClass(UserDO::class.java)
        verify(userMapper).update(userCaptor.capture(), any())
        assertEquals("alice@example.com", userCaptor.value.mail)
    }

    @Test
    fun updateToAnotherUsersMailIsRejected() {
        val mailCodeService = mock(MailCodeService::class.java)
        val userMapper = mock(UserMapper::class.java)
        val service = updateServiceWithMailVerify(mailCodeService, userMapper)
        `when`(mailCodeService.isMailRegistered("bob@example.com")).thenReturn(true)

        assertThrows(ClientException::class.java) { service.updateByUsername(updateRequest("bob@example.com", "123456")) }

        verify(mailCodeService, never()).verifyMailCode(anyString(), anyString())
        verify(userMapper, never()).update(any(), any())
    }

    @Test
    fun updateToNewMailRequiresValidCode() {
        val mailCodeService = mock(MailCodeService::class.java)
        val userMapper = mock(UserMapper::class.java)
        val service = updateServiceWithMailVerify(mailCodeService, userMapper)
        `when`(mailCodeService.verifyMailCode("new@example.com", "000000"))
            .thenThrow(ClientException("邮箱验证码错误或已过期"))

        assertThrows(ClientException::class.java) { service.updateByUsername(updateRequest("New@Example.com", "000000")) }
        verify(userMapper, never()).update(any(), any())

        service.updateByUsername(updateRequest("new@example.com", "123456"))
        verify(mailCodeService).verifyMailCode("new@example.com", "123456")
        verify(userMapper).update(any(), any())
    }
}
