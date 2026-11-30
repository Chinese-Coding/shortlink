package dev.haotangyuan.shortlink.service.impl

import dev.haotangyuan.shortlink.common.biz.user.UserContext
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.API_TOKEN_HASH_KEY
import dev.haotangyuan.shortlink.common.convention.exception.ClientException
import dev.haotangyuan.shortlink.dao.entity.TokenDO
import dev.haotangyuan.shortlink.dao.mapper.TokenMapper
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertThrows
import dev.haotangyuan.shortlink.testsupport.MybatisPlusTestSupport
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.test.util.ReflectionTestUtils

class TokenServiceImplTest {

    init {
        MybatisPlusTestSupport.initTableInfo()
    }

    @AfterEach
    fun clearUserContext() {
        UserContext.removeUser()
    }

    @Test
    fun deleteTokenDoesNotUpdateDatabaseWhenRedisRevocationFails() {
        val tokenMapper = mock(TokenMapper::class.java)
        val stringRedisTemplate = mock(StringRedisTemplate::class.java)
        val service = TokenServiceImpl(stringRedisTemplate)
        ReflectionTestUtils.setField(service, "baseMapper", tokenMapper)
        val token = TokenDO.builder()
            .id(1L)
            .username("alice")
            .tokenHash("hash")
            .build()
        token.delFlag = 0
        `when`(tokenMapper.selectById(1L)).thenReturn(token)
        `when`(stringRedisTemplate.delete(String.format(API_TOKEN_HASH_KEY, "hash")))
            .thenThrow(IllegalStateException("redis unavailable"))
        UserContext.setUsername("alice")

        assertThrows(ClientException::class.java) { service.deleteToken(1L) }

        verify(tokenMapper, never()).updateById(token)
    }

    @Test
    fun disableTokenDoesNotUpdateDatabaseWhenRedisRevocationFails() {
        val tokenMapper = mock(TokenMapper::class.java)
        val stringRedisTemplate = mock(StringRedisTemplate::class.java)
        val service = TokenServiceImpl(stringRedisTemplate)
        ReflectionTestUtils.setField(service, "baseMapper", tokenMapper)
        val token = TokenDO.builder()
            .id(1L)
            .username("alice")
            .tokenHash("hash")
            .enableStatus(0)
            .build()
        token.delFlag = 0
        `when`(tokenMapper.selectById(1L)).thenReturn(token)
        `when`(stringRedisTemplate.delete(String.format(API_TOKEN_HASH_KEY, "hash")))
            .thenThrow(IllegalStateException("redis unavailable"))
        UserContext.setUsername("alice")

        assertThrows(ClientException::class.java) { service.updateStatus(1L, false) }

        verify(tokenMapper, never()).updateById(token)
    }
}
