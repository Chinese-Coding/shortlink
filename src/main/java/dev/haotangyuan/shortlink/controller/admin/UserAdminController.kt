package dev.haotangyuan.shortlink.controller.admin

import cn.hutool.core.bean.BeanUtil
import dev.haotangyuan.shortlink.common.convention.result.Result
import dev.haotangyuan.shortlink.common.convention.result.Results
import dev.haotangyuan.shortlink.dto.req.MailCodeSendReqDTO
import dev.haotangyuan.shortlink.dto.req.UserLoginReqDTO
import dev.haotangyuan.shortlink.dto.req.UserRegisterReqDTO
import dev.haotangyuan.shortlink.dto.req.UserUpdateReqDTO
import dev.haotangyuan.shortlink.toolkit.LinkUtil
import dev.haotangyuan.shortlink.vo.RegisterOptionsVO
import dev.haotangyuan.shortlink.vo.UserActualVO
import dev.haotangyuan.shortlink.vo.UserLoginVO
import dev.haotangyuan.shortlink.vo.UserVO
import dev.haotangyuan.shortlink.service.MailCodeService
import dev.haotangyuan.shortlink.service.UserService
import jakarta.servlet.http.HttpServletRequest
import org.springframework.web.bind.annotation.*

/**
 * 用户管理控制层
 *
 * @author haotangyuan
 */
@RestController
class UserAdminController(
    private val userService: UserService,
    private val mailCodeService: MailCodeService,
) {

    /**
     * 根据用户名查找用户
     */
    @GetMapping("/api/short-link/admin/v1/user/{username}")
    fun getUserByUsername(@PathVariable("username") username: String): Result<UserVO> =
        Results.success(userService.getByUsername(username))

    /**
     * 根据用户名查找用户无脱敏
     */
    @GetMapping("/api/short-link/admin/v1/actual/user/{username}")
    fun getActualUserByUsername(@PathVariable("username") username: String): Result<UserActualVO> =
        Results.success(BeanUtil.toBean(userService.getByUsername(username), UserActualVO::class.java))

    /**
     * 查看用户名是否存在
     */
    @GetMapping("/api/short-link/admin/v1/user/exists")
    fun existsByUsername(@RequestParam("username") username: String): Result<Boolean?> =
        Results.success(userService.existsByUsername(username))

    /**
     * 注册页配置：是否要求邮箱验证码
     */
    @GetMapping("/api/short-link/admin/v1/user/register-options")
    fun registerOptions(): Result<RegisterOptionsVO> =
        Results.success(RegisterOptionsVO(mailVerifyRequired = mailCodeService.isEnabled()))

    /**
     * 发送邮箱验证码（注册和修改邮箱共用）
     */
    @PostMapping("/api/short-link/admin/v1/user/mail-code")
    fun sendMailCode(@RequestBody requestParam: MailCodeSendReqDTO, request: HttpServletRequest): Result<Void> {
        mailCodeService.sendMailCode(requestParam.mail, LinkUtil.getActualIp(request))
        return Results.success()
    }

    /**
     * 用户注册
     */
    @PostMapping("/api/short-link/admin/v1/user")
    fun register(@RequestBody userRegisterReqDTO: UserRegisterReqDTO): Result<Void> {
        userService.register(userRegisterReqDTO)
        return Results.success()
    }

    /**
     * 修改信息
     */
    @PutMapping("/api/short-link/admin/v1/user")
    fun updateUser(@RequestBody userUpdateReqDTO: UserUpdateReqDTO): Result<Void> {
        userService.updateByUsername(userUpdateReqDTO)
        return Results.success()
    }

    /**
     * 用户登录
     */
    @PostMapping("/api/short-link/admin/v1/user/login")
    fun login(@RequestBody userLoginReqDTO: UserLoginReqDTO): Result<UserLoginVO> =
        Results.success(userService.login(userLoginReqDTO))

    /**
     * 检查用户是否登录
     */
    @PostMapping("/api/short-link/admin/v1/user/check-login")
    fun checkLogin(
        @RequestParam("username") username: String,
        @RequestParam("token") token: String,
    ): Result<Boolean?> =
        Results.success(userService.checkLogin(username, token))

    /**
     * 退出登录
     */
    @DeleteMapping("/api/short-link/admin/v1/user/logout")
    fun logout(@RequestParam("username") username: String, @RequestParam("token") token: String): Result<Void> {
        userService.logout(username, token)
        return Results.success()
    }
}
