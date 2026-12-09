package dev.haotangyuan.shortlink.common.biz.user

import com.alibaba.fastjson2.JSON
import com.baomidou.mybatisplus.extension.kotlin.KtQueryWrapper
import dev.haotangyuan.shortlink.common.constant.UserConstant.Companion.PUBLIC_USERNAME
import dev.haotangyuan.shortlink.common.constant.UserConstant.Companion.STATUS_DISABLED
import dev.haotangyuan.shortlink.common.convention.errorcode.BaseErrorCode.USER_NO_PERMISSION
import dev.haotangyuan.shortlink.common.convention.exception.ClientException
import dev.haotangyuan.shortlink.common.convention.result.Results
import dev.haotangyuan.shortlink.dao.entity.UserDO
import dev.haotangyuan.shortlink.dao.mapper.UserMapper
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.core.annotation.AnnotatedElementUtils
import org.springframework.web.method.HandlerMethod
import org.springframework.web.servlet.HandlerInterceptor

/**
 * 按 [RequirePermission] 做授权的拦截器，在 WebMvcConfiguration 里注册两份：
 *
 * - **超管路径**（`/api/short-link/admin/v1/super/` 下），`defaultDeny = true`：
 *   接口没有标注 [RequirePermission] 也返回 403，防止新增超管接口时忘了加权限。
 * - **其他业务路径**，`defaultDeny = false`：只检查标注了 [RequirePermission] 的接口，
 *   没标注的直接放行。用于限制“管理自己的短链接”这类只有普通用户才能做的操作。
 *
 * 执行时机：UserTransmitFilter / ApiTokenAuthFilter 已经校验过登录并设置好 [UserContext]，这里只做授权。
 * 以下情况返回 403：
 * 1. 没有登录用户
 * 2. 匿名创建用的 public 用户，请求的不是 [PUBLIC_PERMISSIONS] 里的权限
 * 3. 用户不存在、已被禁用
 * 4. 用户的角色没有该接口要求的权限
 *
 * 角色每次从数据库读取，不写进会话，这样改角色或禁用账号后立即生效。
 * t_user 按 username 分片，按用户名查一次只落一个分片。
 */
class PermissionInterceptor(
    private val userMapper: UserMapper,
    private val defaultDeny: Boolean = true,
) : HandlerInterceptor {

    override fun preHandle(request: HttpServletRequest, response: HttpServletResponse, handler: Any): Boolean {
        val required = findRequirement(handler)
        if (required == null) {
            if (defaultDeny) {
                forbidden(response)
                return false
            }
            return true
        }
        if (!isAllowed(required.value)) {
            forbidden(response)
            return false
        }
        return true
    }

    /** 先找方法上的注解，再找类上的；不是 Controller 方法时也视为没有标注 */
    private fun findRequirement(handler: Any): RequirePermission? {
        if (handler !is HandlerMethod) return null
        return handler.getMethodAnnotation(RequirePermission::class.java)
            ?: AnnotatedElementUtils.findMergedAnnotation(handler.beanType, RequirePermission::class.java)
    }

    private fun isAllowed(permission: Permission): Boolean {
        val username = UserContext.getUsername()
        if (username.isNullOrBlank()) {
            return false
        }
        // public 不是真实账号，不查库，即使数据库里恰好有同名记录也按固定权限处理
        if (username == PUBLIC_USERNAME) {
            return permission in PUBLIC_PERMISSIONS
        }
        val user = userMapper.selectOne(
            KtQueryWrapper(UserDO::class.java)
                .eq(UserDO::username, username)
                .eq(UserDO::delFlag, 0)
        ) ?: return false
        if (user.status == STATUS_DISABLED) {
            return false
        }
        return permission in Role.fromCode(user.role).permissions
    }

    private fun forbidden(resp: HttpServletResponse) {
        resp.status = HttpServletResponse.SC_FORBIDDEN
        resp.contentType = "application/json;charset=UTF-8"
        resp.writer.print(JSON.toJSONString(Results.failure(ClientException(USER_NO_PERMISSION))))
    }

    companion object {
        /** 匿名用户只能创建短链接（只有创建接口会把请求标记为 public），不能做任何管理操作 */
        val PUBLIC_PERMISSIONS: Set<Permission> = setOf(Permission.OWN_LINK_MANAGE)
    }
}
