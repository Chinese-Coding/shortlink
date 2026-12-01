package dev.haotangyuan.shortlink.common.filter

import dev.haotangyuan.shortlink.common.biz.user.UserContext
import dev.haotangyuan.shortlink.common.config.UserFlowRiskControlConfiguration
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.RedisScript

class UserFlowRiskControlFilterTest {

    @AfterEach
    fun clearUserContext() {
        UserContext.removeUser()
    }

    @Test
    fun readOnlyRequestsDoNotConsumeTheWriteQuota() {
        val redisTemplate = mock(StringRedisTemplate::class.java)
        val filter = UserFlowRiskControlFilter(
            redisTemplate,
            mock(UserFlowRiskControlConfiguration::class.java),
        )
        val request = mock(HttpServletRequest::class.java)
        val response = mock(HttpServletResponse::class.java)
        val chain = mock(FilterChain::class.java)
        `when`(request.method).thenReturn("GET")
        UserContext.setUsername("alice")

        filter.doFilter(request, response, chain)

        verify(chain).doFilter(request, response)
        verify(redisTemplate, never()).execute(any<RedisScript<Long>>(), any<List<String>>(), any<Any>())
    }

    @Test
    fun unauthenticatedWritesDoNotShareAGlobalPublicQuota() {
        val redisTemplate = mock(StringRedisTemplate::class.java)
        val filter = UserFlowRiskControlFilter(
            redisTemplate,
            mock(UserFlowRiskControlConfiguration::class.java),
        )
        val request = mock(HttpServletRequest::class.java)
        val response = mock(HttpServletResponse::class.java)
        val chain = mock(FilterChain::class.java)
        `when`(request.method).thenReturn("POST")

        filter.doFilter(request, response, chain)

        verify(chain).doFilter(request, response)
        verify(redisTemplate, never()).execute(any<RedisScript<Long>>(), any<List<String>>(), any<Any>())
    }
}
