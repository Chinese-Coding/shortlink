package dev.haotangyuan.shortlink.service.impl

import cn.hutool.core.util.StrUtil
import com.baomidou.mybatisplus.extension.kotlin.KtQueryWrapper
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl
import dev.haotangyuan.shortlink.common.biz.user.UserContext
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.API_TOKEN_HASH_KEY
import dev.haotangyuan.shortlink.common.convention.exception.ClientException
import dev.haotangyuan.shortlink.dao.entity.TokenDO
import dev.haotangyuan.shortlink.dao.mapper.TokenMapper
import dev.haotangyuan.shortlink.dto.req.TokenCreateReqDTO
import dev.haotangyuan.shortlink.service.TokenService
import dev.haotangyuan.shortlink.vo.TokenVO
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.types.Expiration
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Date
import java.util.Objects
import java.util.UUID
import java.util.concurrent.TimeUnit

@Service
class TokenServiceImpl(
    private val stringRedisTemplate: StringRedisTemplate,
) : ServiceImpl<TokenMapper, TokenDO>(), TokenService {

    @Transactional(rollbackFor = [Exception::class])
    override fun createToken(req: TokenCreateReqDTO): String {
        val username = UserContext.getUsername() ?: throw NullPointerException("用户未登录")
        validateCreateRequest(req)
        val tokenCount = baseMapper.selectCount(
            KtQueryWrapper(TokenDO::class.java)
                .eq(TokenDO::username, username)
                .eq(TokenDO::delFlag, 0)
        )
        if (tokenCount >= MAX_TOKEN_COUNT) {
            throw ClientException("每个用户最多创建 $MAX_TOKEN_COUNT 个令牌")
        }
        val token = UUID.randomUUID().toString().replace("-", "")
        val tokenHash = sha256Hex(token)
        val last4 = token.substring(maxOf(0, token.length - 4))
        val entity = TokenDO(
            username = username,
            tokenHash = tokenHash,
            tokenLast4 = last4,
            name = StrUtil.blankToDefault(req.name, "默认令牌"),
            enableStatus = 0,
            validDate = req.validDate,
            describe = req.describe,
        )
        if (baseMapper.insert(entity) < 1) {
            throw ClientException("创建令牌失败")
        }
        writeRedisMapping(tokenHash, username, req.validDate)
        return token
    }

    override fun listTokens(): List<TokenVO> {
        val username = UserContext.getUsername() ?: throw NullPointerException("用户未登录")
        val qw = KtQueryWrapper(TokenDO::class.java)
            .eq(TokenDO::username, username)
            .eq(TokenDO::delFlag, 0)
            .orderByDesc(TokenDO::updateTime)
        val list: List<TokenDO> = baseMapper.selectList(qw)
        return list.map { each ->
            TokenVO(
                id = each.id,
                name = each.name,
                enableStatus = each.enableStatus,
                validDate = each.validDate,
                describe = each.describe,
                updateTime = each.updateTime,
                tokenMasked = mask(each.tokenLast4),
            )
        }
    }

    @Transactional(rollbackFor = [Exception::class])
    override fun deleteToken(id: Long?) {
        val username = UserContext.getUsername() ?: throw NullPointerException("用户未登录")
        val token: TokenDO? = baseMapper.selectById(id)
        if (token == null || token.username != username || token.delFlag != 0) {
            throw ClientException("令牌不存在")
        }
        deleteRedisMapping(token.tokenHash)
        token.delFlag = 1
        if (baseMapper.updateById(token) < 1) {
            throw ClientException("删除令牌失败")
        }
    }

    @Transactional(rollbackFor = [Exception::class])
    override fun updateStatus(id: Long?, enable: Boolean?) {
        val username = UserContext.getUsername() ?: throw NullPointerException("用户未登录")
        val token: TokenDO? = baseMapper.selectById(id)
        if (token == null || token.username != username || token.delFlag != 0) {
            throw ClientException("令牌不存在")
        }
        if (enable == true) {
            val validDate = token.validDate
            if (validDate != null && validDate.time <= System.currentTimeMillis()) {
                throw ClientException("令牌已过期")
            }
            token.enableStatus = 0
            if (baseMapper.updateById(token) < 1) {
                throw ClientException("更新令牌失败")
            }
            writeRedisMapping(token.tokenHash, username, token.validDate)
        } else {
            deleteRedisMapping(token.tokenHash)
            token.enableStatus = 1
            if (baseMapper.updateById(token) < 1) {
                throw ClientException("更新令牌失败")
            }
        }
    }

    private fun deleteRedisMapping(tokenHash: String?) {
        try {
            stringRedisTemplate.delete(String.format(API_TOKEN_HASH_KEY, tokenHash))
        } catch (e: Exception) {
            logger.error("Delete api-token mapping error", e)
            throw ClientException("令牌吊销失败")
        }
    }

    private fun writeRedisMapping(tokenHash: String?, username: String, validDate: Date?) {
        val key = String.format(API_TOKEN_HASH_KEY, tokenHash)
        try {
            if (validDate == null) {
                stringRedisTemplate.opsForValue().set(key, username)
            } else {
                val ttl = validDate.time - System.currentTimeMillis()
                if (ttl <= 0) throw ClientException("令牌过期时间无效")
                stringRedisTemplate.opsForValue().set(key, username, Expiration.from(ttl, TimeUnit.MILLISECONDS))
            }
        } catch (e: ClientException) {
            throw e
        } catch (e: Exception) {
            logger.error("Write api-token mapping error", e)
            throw ClientException("令牌写入失败")
        }
    }

    private fun mask(last4: String?): String {
        if (StrUtil.isBlank(last4)) return ""
        return "****$last4"
    }

    private fun validateCreateRequest(req: TokenCreateReqDTO?) {
        if (req == null) {
            throw ClientException("令牌参数不能为空")
        }
        val name = req.name
        if (name != null && name.length > 128) {
            throw ClientException("令牌名称过长")
        }
        val describe = req.describe
        if (describe != null && describe.length > 255) {
            throw ClientException("令牌描述过长")
        }
        val validDate = req.validDate
        if (validDate != null && !validDate.after(Date())) {
            throw ClientException("令牌过期时间无效")
        }
    }

    private fun sha256Hex(s: String): String {
        try {
            val md = MessageDigest.getInstance("SHA-256")
            val bytes = md.digest(s.toByteArray(StandardCharsets.UTF_8))
            val sb = StringBuilder(bytes.size * 2)
            for (b in bytes) sb.append(String.format("%02x", b))
            return sb.toString()
        } catch (e: Exception) {
            throw ClientException("生成令牌失败")
        }
    }

    private companion object {
        const val MAX_TOKEN_COUNT = 20
        private val logger: Logger = LoggerFactory.getLogger(TokenServiceImpl::class.java)
    }
}
