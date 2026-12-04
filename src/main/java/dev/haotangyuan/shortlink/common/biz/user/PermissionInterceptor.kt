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
import org.springframework.stereotype.Component
import org.springframework.web.method.HandlerMethod
import org.springframework.web.servlet.HandlerInterceptor

/**
 * 超管路径的权限拦截器，只注册在 `/api/short-link/admin/v1/super/` 下（见 WebMvcConfiguration）。
 *
 * 执行时机：UserTransmitFilter 已经校验过登录并设置好 [UserContext]，这里只做授权。
 * 规则是默认拒绝，以下任一情况都返回 403：
 * 1. 接口没有标注 [RequirePermission]（防止新增接口时忘了加权限）
 * 2. 没有登录用户，或者是匿名创建用的 public 用户
 * 3. 用户不存在、已被禁用
 * 4. 用户的角色没有该接口要求的权限
 *
 * 角色每次从数据库读取，不写进会话，这样改角色或禁用账号后立即生效。
 * 超管接口访问量很小，按唯一用户名查一次的开销可以接受。
 * API Token 只能访问 `/api/short-link/v1/` 下的接口，不会到达这里。
 */
@Component
class PermissionInterceptor(
    private val userMapper: UserMapper,
) : HandlerInterceptor {

    override fun preHandle(request: HttpServletRequest, response: HttpServletResponse, handler: Any): Boolean {
        val required = findRequirement(handler)
        if (required == null || !isAllowed(required.value)) {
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
        if (username.isNullOrBlank() || username == PUBLIC_USERNAME) {
            return false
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
}
