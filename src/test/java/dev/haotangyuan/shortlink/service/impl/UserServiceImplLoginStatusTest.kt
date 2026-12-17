package dev.haotangyuan.shortlink.service.impl

import dev.haotangyuan.shortlink.common.bloom.RedisBloomFilter
import dev.haotangyuan.shortlink.common.constant.UserConstant.Companion.STATUS_DISABLED
import dev.haotangyuan.shortlink.common.convention.exception.ClientException
import dev.haotangyuan.shortlink.dao.entity.UserDO
import dev.haotangyuan.shortlink.dao.mapper.UserMapper
import dev.haotangyuan.shortlink.dto.req.UserLoginReqDTO
import dev.haotangyuan.shortlink.service.GroupService
import dev.haotangyuan.shortlink.service.MailCodeService
import dev.haotangyuan.shortlink.testsupport.MybatisPlusTestSupport
import dev.haotangyuan.shortlink.toolkit.HashUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import org.redisson.api.RedissonClient
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.test.util.ReflectionTestUtils

/** 被超管禁用的账号不能登录 */
class UserServiceImplLoginStatusTest {

    init {
        MybatisPlusTestSupport.initTableInfo()
    }

    @Suppress("UNCHECKED_CAST")
    private fun serviceWith(user: UserDO, redis: StringRedisTemplate): UserServiceImpl {
        val userMapper = mock(UserMapper::class.java)
        `when`(userMapper.selectOne(any())).thenReturn(user)
        val service = UserServiceImpl(
            mock(RedisBloomFilter::class.java),
            mock(RedissonClient::class.java),
            redis,
            mock(GroupService::class.java),
            mock(MailCodeService::class.java),
        )
        ReflectionTestUtils.setField(service, "baseMapper", userMapper)
        return service
    }

    private fun loginReq() = UserLoginReqDTO().apply {
        username = "alice"
        password = "a-long-enough-password"
    }

    @Test
    fun disabledUserCannotLoginEvenWithTheRightPassword() {
        val redis = mock(StringRedisTemplate::class.java)
        val user = UserDO().apply {
            username = "alice"
            password = HashUtil.encryptByBcrypt("a-long-enough-password")
            status = STATUS_DISABLED
        }

        val ex = assertThrows(ClientException::class.java) { serviceWith(user, redis).login(loginReq()) }

        assertEquals("A000211", ex.errorCode)
        // 不能创建任何会话
        verifyNoInteractions(redis)
    }

    @Test
    fun wrongPasswordIsReportedBeforeTheDisabledState() {
        val user = UserDO().apply {
            username = "alice"
            password = HashUtil.encryptByBcrypt("another-password-123")
            status = STATUS_DISABLED
        }

        val ex = assertThrows(ClientException::class.java) {
            serviceWith(user, mock(StringRedisTemplate::class.java)).login(loginReq())
        }

        // 不知道密码的人看不到账号是否被禁用
        assertEquals("密码错误", ex.errorMessage)
    }
}
