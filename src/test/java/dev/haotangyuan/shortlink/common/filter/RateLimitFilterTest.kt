package dev.haotangyuan.shortlink.common.filter

import com.google.common.util.concurrent.RateLimiter
import dev.haotangyuan.shortlink.common.config.RateLimitProperties
import jakarta.servlet.FilterChain
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import java.util.concurrent.TimeUnit

class RateLimitFilterTest {

    private val createRateLimiter: RateLimiter = mock(RateLimiter::class.java)
    private val redirectRateLimiter: RateLimiter = mock(RateLimiter::class.java)
    private val statsRateLimiter: RateLimiter = mock(RateLimiter::class.java)
    private val filterChain: FilterChain = mock(FilterChain::class.java)

    private lateinit var filter: RateLimitFilter

    @BeforeEach
    fun setUp() {
        val properties = RateLimitProperties()
        properties.create!!.timeout = 17
        properties.redirect!!.timeout = 19
        properties.stats!!.timeout = 23
        filter = RateLimitFilter(createRateLimiter, redirectRateLimiter, statsRateLimiter, properties)
    }

    @Test
    fun appliesExistingPermitCountsToAllCreationPaths() {
        `when`(createRateLimiter.tryAcquire(anyInt(), anyLong(), eq(TimeUnit.MILLISECONDS))).thenReturn(true)

        for (path in listOf(
            "/api/short-link/v1/create",
            "/api/short-link/admin/v1/create",
            "/api/short-link/v1/create/batch",
            "/api/short-link/admin/v1/create/batch",
        )) {
            // doFilterInternal 在 Kotlin 中是 protected，改为通过公开的 doFilter 入口调用。
            filter.doFilter(postRequest(path), MockHttpServletResponse(), filterChain)
        }

        verify(createRateLimiter, times(2)).tryAcquire(1, 17, TimeUnit.MILLISECONDS)
        verify(createRateLimiter, times(2)).tryAcquire(5, 17, TimeUnit.MILLISECONDS)
        verify(filterChain, times(4)).doFilter(any(), any())
        verifyNoInteractions(redirectRateLimiter, statsRateLimiter)
    }

    @Test
    fun usesDedicatedLimitersForRedirectAndStatisticsPaths() {
        `when`(redirectRateLimiter.tryAcquire(anyInt(), anyLong(), eq(TimeUnit.MILLISECONDS))).thenReturn(true)
        `when`(statsRateLimiter.tryAcquire(anyInt(), anyLong(), eq(TimeUnit.MILLISECONDS))).thenReturn(true)

        filter.doFilter(getRequest("/abc123"), MockHttpServletResponse(), filterChain)
        filter.doFilter(getRequest("/api/short-link/admin/v1/stats"), MockHttpServletResponse(), filterChain)

        verify(redirectRateLimiter).tryAcquire(1, 19, TimeUnit.MILLISECONDS)
        verify(statsRateLimiter).tryAcquire(1, 23, TimeUnit.MILLISECONDS)
        verify(filterChain, times(2)).doFilter(any(), any())
        verifyNoInteractions(createRateLimiter)
    }

    @Test
    fun returnsTooManyRequestsWithoutCallingTheChainWhenCreationLimitRejects() {
        `when`(createRateLimiter.tryAcquire(1, 17, TimeUnit.MILLISECONDS)).thenReturn(false)
        val response = MockHttpServletResponse()

        filter.doFilter(postRequest("/api/short-link/v1/create"), response, filterChain)

        assertEquals(429, response.status)
        verifyNoInteractions(filterChain, redirectRateLimiter, statsRateLimiter)
    }

    private fun getRequest(path: String): MockHttpServletRequest {
        val request = MockHttpServletRequest("GET", path)
        request.requestURI = path
        return request
    }

    private fun postRequest(path: String): MockHttpServletRequest {
        val request = MockHttpServletRequest("POST", path)
        request.requestURI = path
        return request
    }
}
