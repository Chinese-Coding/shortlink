package dev.haotangyuan.shortlink.common.biz.user

import dev.haotangyuan.shortlink.common.constant.UserConstant.Companion.PUBLIC_USERNAME
import dev.haotangyuan.shortlink.dao.entity.UserDO
import dev.haotangyuan.shortlink.dao.mapper.UserMapper
import dev.haotangyuan.shortlink.testsupport.MybatisPlusTestSupport
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.web.method.HandlerMethod

class PermissionInterceptorTest {

    init {
        MybatisPlusTestSupport.initTableInfo()
    }

    private val userMapper: UserMapper = mock(UserMapper::class.java)
    private val interceptor = PermissionInterceptor(userMapper, defaultDeny = true)
    private val businessInterceptor = PermissionInterceptor(userMapper, defaultDeny = false)

    /** 模拟几个接口：超管接口、普通用户写接口、没有标注权限的接口 */
    class DummyController {
        @RequirePermission(Permission.USER_READ)
        fun guarded() {
        }

        @RequirePermission(Permission.OWN_LINK_MANAGE)
        fun ownLinkWrite() {
        }

        fun unguarded() {
        }
    }

    @AfterEach
    fun clearUserContext() {
        UserContext.removeUser()
    }

    private fun handler(method: String) =
        HandlerMethod(DummyController(), DummyController::class.java.getMethod(method))

    private fun user(role: String?, status: Int? = 0) = UserDO().apply {
        username = "alice"
        this.role = role
        this.status = status
    }

    private fun call(
        method: String,
        target: PermissionInterceptor = interceptor,
    ): Pair<Boolean, MockHttpServletResponse> {
        val response = MockHttpServletResponse()
        val allowed = target.preHandle(MockHttpServletRequest(), response, handler(method))
        return allowed to response
    }

    @Test
    fun superAdminCanCallAGuardedEndpoint() {
        UserContext.setUsername("alice")
        `when`(userMapper.selectOne(any())).thenReturn(user("SUPER_ADMIN"))

        val (allowed, response) = call("guarded")

        assertTrue(allowed)
        assertEquals(200, response.status)
    }

    @Test
    fun normalUserGets403() {
        UserContext.setUsername("alice")
        `when`(userMapper.selectOne(any())).thenReturn(user("USER"))

        val (allowed, response) = call("guarded")

        assertFalse(allowed)
        assertEquals(403, response.status)
        assertTrue(response.contentAsString.contains("A000210"))
    }

    @Test
    fun endpointWithoutAnnotationIsDeniedEvenForSuperAdmin() {
        UserContext.setUsername("alice")
        `when`(userMapper.selectOne(any())).thenReturn(user("SUPER_ADMIN"))

        val (allowed, response) = call("unguarded")

        assertFalse(allowed)
        assertEquals(403, response.status)
    }

    @Test
    fun disabledSuperAdminIsDenied() {
        UserContext.setUsername("alice")
        `when`(userMapper.selectOne(any())).thenReturn(user("SUPER_ADMIN", status = 1))

        assertFalse(call("guarded").first)
    }

    @Test
    fun missingOrDeletedUserIsDenied() {
        UserContext.setUsername("alice")
        `when`(userMapper.selectOne(any())).thenReturn(null)

        assertFalse(call("guarded").first)
    }

    @Test
    fun anonymousAndPublicUsersAreDeniedWithoutQueryingTheDatabase() {
        // 没有登录用户
        assertFalse(call("guarded").first)
        // 匿名创建短链用的 public 用户，即使数据库里恰好有同名的超管记录也不放行
        UserContext.setUsername(PUBLIC_USERNAME)
        assertFalse(call("guarded").first)

        verify(userMapper, never()).selectOne(any())
    }

    @Test
    fun businessPathsLetUnannotatedEndpointsThroughWithoutQueryingTheDatabase() {
        UserContext.setUsername("alice")

        assertTrue(call("unguarded", businessInterceptor).first)

        verify(userMapper, never()).selectOne(any())
    }

    @Test
    fun normalUserCanManageOwnLinksButSuperAdminCannot() {
        UserContext.setUsername("alice")
        `when`(userMapper.selectOne(any())).thenReturn(user("USER"))
        assertTrue(call("ownLinkWrite", businessInterceptor).first)

        `when`(userMapper.selectOne(any())).thenReturn(user("SUPER_ADMIN"))
        val (allowed, response) = call("ownLinkWrite", businessInterceptor)
        assertFalse(allowed)
        assertEquals(403, response.status)
    }

    @Test
    fun disabledNormalUserCannotManageOwnLinks() {
        UserContext.setUsername("alice")
        `when`(userMapper.selectOne(any())).thenReturn(user("USER", status = 1))

        assertFalse(call("ownLinkWrite", businessInterceptor).first)
    }

    @Test
    fun publicUserCanCreateLinksButCannotCallAdminEndpoints() {
        UserContext.setUsername(PUBLIC_USERNAME)

        assertTrue(call("ownLinkWrite", businessInterceptor).first)
        assertFalse(call("guarded").first)
        // public 不是真实账号，不查库
        verify(userMapper, never()).selectOne(any())
    }

    @Test
    fun nonControllerHandlersAreDenied() {
        UserContext.setUsername("alice")
        val response = MockHttpServletResponse()

        val allowed = interceptor.preHandle(MockHttpServletRequest(), response, Any())

        assertFalse(allowed)
        assertEquals(403, response.status)
    }
}
