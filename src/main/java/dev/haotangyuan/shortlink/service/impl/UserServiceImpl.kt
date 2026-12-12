package dev.haotangyuan.shortlink.service.impl

import cn.hutool.core.bean.BeanUtil
import cn.hutool.core.lang.UUID
import com.baomidou.mybatisplus.extension.kotlin.KtQueryWrapper
import com.baomidou.mybatisplus.extension.kotlin.KtUpdateWrapper
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl
import dev.haotangyuan.shortlink.common.biz.user.Role
import dev.haotangyuan.shortlink.common.biz.user.UserContext
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.LOCK_USER_REGISTER_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.SESSION_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.USER_LOGIN_KEY
import dev.haotangyuan.shortlink.common.constant.UserConstant.Companion.STATUS_DISABLED
import dev.haotangyuan.shortlink.common.convention.errorcode.BaseErrorCode.USER_DISABLED
import dev.haotangyuan.shortlink.common.convention.errorcode.BaseErrorCode.USER_EXIST
import dev.haotangyuan.shortlink.common.convention.errorcode.BaseErrorCode.USER_NAME_EXIST
import dev.haotangyuan.shortlink.common.convention.errorcode.BaseErrorCode.USER_NULL
import dev.haotangyuan.shortlink.common.convention.errorcode.BaseErrorCode.USER_SAVE_ERROR
import dev.haotangyuan.shortlink.common.convention.errorcode.BaseErrorCode.USER_TOKEN_FAIL
import dev.haotangyuan.shortlink.common.convention.exception.ClientException
import dev.haotangyuan.shortlink.dao.entity.UserDO
import dev.haotangyuan.shortlink.dao.mapper.GroupMapper
import dev.haotangyuan.shortlink.dao.mapper.UserMapper
import dev.haotangyuan.shortlink.dto.req.UserLoginReqDTO
import dev.haotangyuan.shortlink.dto.req.UserRegisterReqDTO
import dev.haotangyuan.shortlink.dto.req.UserUpdateReqDTO
import dev.haotangyuan.shortlink.service.GroupService
import dev.haotangyuan.shortlink.service.UserService
import dev.haotangyuan.shortlink.toolkit.HashUtil
import dev.haotangyuan.shortlink.vo.UserLoginVO
import dev.haotangyuan.shortlink.vo.UserVO
import org.redisson.api.RBloomFilter
import org.redisson.api.RedissonClient
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.beans.BeanUtils
import org.springframework.beans.factory.annotation.Value
import org.springframework.core.io.ClassPathResource
import org.springframework.dao.DuplicateKeyException
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.DefaultRedisScript
import org.springframework.data.redis.core.types.Expiration
import org.springframework.scripting.support.ResourceScriptSource
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.concurrent.TimeUnit

/**
 * 用户接口实现层
 *
 * @author: haotangyuan
 */
@Service
class UserServiceImpl(
    private val userRegisterCachePenetrationBloomFilter: RBloomFilter<String>,
    private val redissonClient: RedissonClient,
    private val stringRedisTemplate: StringRedisTemplate,
    private val groupService: GroupService,
    private val groupMapper: GroupMapper,
) : ServiceImpl<UserMapper, UserDO>(), UserService {

    @field:Value($$"${short-link.session-ttl-minutes:30}")
    private var sessionTtlMinutes: Int = 0

    override fun getByUsername(username: String): UserVO {
        if (UserContext.getUsername() != username) {
            throw ClientException("无权查看其他用户的信息")
        }
        val queryWrapper = KtQueryWrapper(UserDO::class.java)
            .eq(UserDO::username, username)
            .eq(UserDO::delFlag, 0)
        val userDO: UserDO = baseMapper.selectOne(queryWrapper) ?: throw ClientException(USER_NULL)
        val result = UserVO()
        BeanUtils.copyProperties(userDO, result)
        // 未知角色按普通用户处理，与 PermissionInterceptor 的判断保持一致
        val role = Role.fromCode(userDO.role)
        result.role = role.code
        result.permissions = role.permissions.map { it.code }
        return result
    }

    override fun existsByUsername(username: String): Boolean? {
        if (username.isBlank() || username.length > 64) {
            return false
        }
        if (!userRegisterCachePenetrationBloomFilter.contains(username)) {
            return false
        }
        val queryWrapper = KtQueryWrapper(UserDO::class.java)
            .eq(UserDO::username, username)
            .eq(UserDO::delFlag, 0)
        return baseMapper.selectCount(queryWrapper) > 0
    }

    @Transactional(rollbackFor = [Exception::class])
    override fun register(userRegisterReqDTO: UserRegisterReqDTO) {
        val username = validateRegistration(userRegisterReqDTO)
        if (existsByUsername(username) == true) {
            throw ClientException(USER_NAME_EXIST)
        }
        val lock = redissonClient.getLock(LOCK_USER_REGISTER_KEY + username)
        if (!lock.tryLock()) {
            throw ClientException(USER_NAME_EXIST)
        }
        try {
            val userDO = BeanUtil.toBean(userRegisterReqDTO, UserDO::class.java)
            userDO.password = HashUtil.encryptByBcrypt(userRegisterReqDTO.password)
            val inserted = baseMapper.insert(userDO)
            if (inserted < 1) {
                throw ClientException(USER_SAVE_ERROR)
            }
            groupService.saveGroup(username, "默认分组")
            userRegisterCachePenetrationBloomFilter.add(username)
        } catch (_: DuplicateKeyException) {
            throw ClientException(USER_EXIST)
        } finally {
            lock.unlock()
        }
    }

    override fun updateByUsername(userUpdateReqDTO: UserUpdateReqDTO) {
        // 权限校验：仅允许当前登录用户修改自己的信息
        val currentUsername = UserContext.getUsername()
        if (currentUsername == null || currentUsername != userUpdateReqDTO.username) {
            throw ClientException("无权修改其他用户的信息")
        }
        val updateWrapper = KtUpdateWrapper(UserDO::class.java)
            .eq(UserDO::username, userUpdateReqDTO.username)
            .eq(UserDO::delFlag, 0)
        val userDO = BeanUtil.toBean(userUpdateReqDTO, UserDO::class.java)
        if (userDO.phone?.contains("*") == true) {
            userDO.phone = null
        }
        val password = userUpdateReqDTO.password
        if (!password.isNullOrEmpty()) {
            validatePassword(password)
            userDO.password = HashUtil.encryptByBcrypt(password)
        }
        if (baseMapper.update(userDO, updateWrapper) < 1) {
            throw ClientException(USER_NULL)
        }
    }

    override fun login(userLoginReqDTO: UserLoginReqDTO): UserLoginVO {
        val username = userLoginReqDTO.username
        val password = userLoginReqDTO.password
        if (username.isNullOrBlank() || password.isNullOrBlank()) {
            throw ClientException("用户名和密码不能为空")
        }
        val queryWrapper = KtQueryWrapper(UserDO::class.java)
            .eq(UserDO::username, username)
            .eq(UserDO::delFlag, 0)
        val userDO: UserDO = baseMapper.selectOne(queryWrapper) ?: throw ClientException("用户不存在")
        // BCrypt 密码校验
        if (!HashUtil.decryptByBcrypt(password, userDO.password)) {
            throw ClientException("密码错误")
        }
        // 被超管禁用的账号不能登录。放在密码校验之后，避免向不知道密码的人透露账号状态
        if (userDO.status == STATUS_DISABLED) {
            throw ClientException(USER_DISABLED)
        }
        val ttl = Expiration.from(sessionTtlMinutes.toLong(), TimeUnit.MINUTES)
        val loginKey = USER_LOGIN_KEY + username
        // 已有未过期的会话就复用旧 token，否则生成新 token 并写入用户名 -> token 索引
        val existingToken = stringRedisTemplate.opsForHash<Any, Any>().keys(loginKey).firstOrNull()?.toString()
        val token = existingToken ?: UUID.randomUUID().toString().also {
            stringRedisTemplate.opsForHash<Any, Any>().put(loginKey, it, "1")
        }
        // 写入（或续期）token -> 用户名的会话映射，并续期用户名 -> token 索引
        stringRedisTemplate.opsForValue().set(String.format(SESSION_KEY, token), username, ttl)
        stringRedisTemplate.expire(loginKey, ttl)
        return UserLoginVO(token)
    }

    override fun checkLogin(username: String, token: String): Boolean? {
        val actualUsername = stringRedisTemplate.opsForValue().get(String.format(SESSION_KEY, token))
        return actualUsername != null && actualUsername == username
    }

    override fun logout(username: String, token: String) {
        // 幂等：即使 token 已过期或不存在也返回成功
        val key = String.format(SESSION_KEY, token)
        val actualUsername: String? = try {
            stringRedisTemplate.opsForValue().get(key)
        } catch (ex: Exception) {
            logger.warn("Logout read session error, username={}", username, ex)
            return
        }
        if (actualUsername == null) {
            return
        }
        if (actualUsername != username) {
            throw ClientException(USER_TOKEN_FAIL)
        }
        try {
            stringRedisTemplate.delete(key)
        } catch (ex: Exception) {
            logger.warn("Logout delete session error, username={}", username, ex)
        }
        try {
            stringRedisTemplate.opsForHash<Any, Any>().delete(USER_LOGIN_KEY + actualUsername, token)
        } catch (ex: Exception) {
            logger.warn("Logout delete token index error, username={}", actualUsername, ex)
        }
    }

    /**
     * 校验注册参数，返回校验通过的用户名
     */
    private fun validateRegistration(requestParam: UserRegisterReqDTO): String {
        val username = requestParam.username
        if (username.isNullOrBlank() || username.length > 64) {
            throw ClientException("用户名长度应为 1-64 个字符")
        }
        validatePassword(requestParam.password)
        val realName = requestParam.realName
        if (realName != null && realName.length > 256) {
            throw ClientException("真实姓名过长")
        }
        val phone = requestParam.phone
        if (phone != null && phone.length > 128) {
            throw ClientException("手机号过长")
        }
        val mail = requestParam.mail
        if (mail != null && mail.length > 512) {
            throw ClientException("邮箱过长")
        }
        return username
    }

    private fun validatePassword(password: String?) {
        if (password == null || password.length < 8 || password.length > 72) {
            throw ClientException("密码长度应为 8-72 个字符")
        }
    }

    private companion object {
        private val logger: Logger = LoggerFactory.getLogger(UserServiceImpl::class.java)

        const val USER_GIDS_REFRESH_LUA_SCRIPT_PATH = "lua/user_gids_refresh.lua"

        val USER_GIDS_REFRESH_SCRIPT: DefaultRedisScript<Long> = DefaultRedisScript<Long>().apply {
            resultType = Long::class.javaObjectType
            setScriptSource(ResourceScriptSource(ClassPathResource(USER_GIDS_REFRESH_LUA_SCRIPT_PATH)))
        }
    }
}
