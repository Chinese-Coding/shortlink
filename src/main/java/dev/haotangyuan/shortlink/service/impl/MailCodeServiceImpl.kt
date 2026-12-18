package dev.haotangyuan.shortlink.service.impl

import com.baomidou.mybatisplus.extension.kotlin.KtQueryWrapper
import dev.haotangyuan.shortlink.common.config.MailVerifyProperties
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.MAIL_CODE_ATTEMPT_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.MAIL_CODE_COOLDOWN_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.MAIL_CODE_GLOBAL_DAILY_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.MAIL_CODE_IP_DAILY_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.MAIL_CODE_KEY
import dev.haotangyuan.shortlink.common.convention.errorcode.BaseErrorCode.MAIL_CODE_ERROR
import dev.haotangyuan.shortlink.common.convention.errorcode.BaseErrorCode.MAIL_CODE_TOO_FREQUENT
import dev.haotangyuan.shortlink.common.convention.errorcode.BaseErrorCode.MAIL_EXIST_ERROR
import dev.haotangyuan.shortlink.common.convention.errorcode.BaseErrorCode.MAIL_VERIFY_ERROR
import dev.haotangyuan.shortlink.common.convention.exception.ClientException
import dev.haotangyuan.shortlink.common.convention.exception.ServiceException
import dev.haotangyuan.shortlink.dao.entity.UserDO
import dev.haotangyuan.shortlink.dao.mapper.UserMapper
import dev.haotangyuan.shortlink.service.MailCodeService
import dev.haotangyuan.shortlink.toolkit.MailAddressUtil
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Value
import org.springframework.core.io.ClassPathResource
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.DefaultRedisScript
import org.springframework.mail.SimpleMailMessage
import org.springframework.mail.javamail.JavaMailSender
import org.springframework.scripting.support.ResourceScriptSource
import org.springframework.stereotype.Service
import java.security.SecureRandom
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * 邮箱验证码实现，注册和修改邮箱共用
 *
 * 验证码存在 Redis，频率限制和校验都用 Lua 脚本保证原子性：
 * - 同一邮箱 resendIntervalSeconds 内只能发一次
 * - 同一 IP、全站每天的发送次数有上限，全站上限用于兜底伪造 IP 的情况
 * - 验证码输错 maxAttempts 次即作废，防止在有效期内暴力枚举 6 位数字
 */
@Service
class MailCodeServiceImpl(
    private val stringRedisTemplate: StringRedisTemplate,
    private val userMapper: UserMapper,
    private val properties: MailVerifyProperties,
    // 没配置 spring.mail.host 时容器里没有 JavaMailSender，此时验证码只打印到日志，方便本地开发
    private val mailSenderProvider: ObjectProvider<JavaMailSender>,
) : MailCodeService {

    @field:Value($$"${spring.mail.username:}")
    private var mailUsername: String = ""

    override fun isEnabled(): Boolean = properties.enable

    override fun sendMailCode(mail: String?, clientIp: String?) {
        if (!properties.enable) {
            throw ClientException("未开启邮箱验证")
        }
        val normalized = MailAddressUtil.normalize(mail)
        if (normalized == null || !MailAddressUtil.isValid(normalized)) {
            throw ClientException(MAIL_VERIFY_ERROR)
        }
        // 先占用发送名额再查邮箱是否已注册：否则查询已注册邮箱不受限频，可以被用来无限枚举
        acquireSendQuota(normalized, clientIp ?: "unknown")
        if (isMailRegistered(normalized)) {
            throw ClientException(MAIL_EXIST_ERROR)
        }
        val code = generateCode()
        stringRedisTemplate.opsForValue()
            .set(String.format(MAIL_CODE_KEY, normalized), code, properties.codeTtlSeconds, TimeUnit.SECONDS)
        // 新验证码重新计算输错次数
        stringRedisTemplate.delete(String.format(MAIL_CODE_ATTEMPT_KEY, normalized))
        try {
            deliver(normalized, code)
            logger.info("验证码发送成功: {}", code)
        } catch (ex: Exception) {
            // 发送失败时撤销验证码和冷却，用户可以立即重试；已占用的每日次数不退回
            stringRedisTemplate.delete(
                listOf(String.format(MAIL_CODE_KEY, normalized), String.format(MAIL_CODE_COOLDOWN_KEY, normalized)),
            )
            logger.error("邮箱验证码发送失败, mail={}", normalized, ex)
            throw ServiceException("验证码发送失败，请稍后重试")
        }
    }

    override fun verifyMailCode(mail: String, code: String?) {
        val input = code?.trim()
        if (input.isNullOrEmpty()) {
            throw ClientException("请输入邮箱验证码")
        }
        val result = stringRedisTemplate.execute(
            VERIFY_SCRIPT,
            listOf(String.format(MAIL_CODE_KEY, mail), String.format(MAIL_CODE_ATTEMPT_KEY, mail)),
            input,
            properties.maxAttempts.toString(),
        )
        when (result) {
            1L -> return
            -2L -> throw ClientException("验证码输错次数过多，请重新获取", MAIL_CODE_ERROR)
            else -> throw ClientException(MAIL_CODE_ERROR)
        }
    }

    override fun isMailRegistered(mail: String): Boolean {
        // mail 列由 ShardingSphere 用 AES 加密存储，同一明文的密文固定，按等值查询会被改写成密文比较
        val queryWrapper = KtQueryWrapper(UserDO::class.java)
            .eq(UserDO::mail, mail)
            .eq(UserDO::delFlag, 0)
        return userMapper.selectCount(queryWrapper) > 0
    }

    /**
     * 检查并占用发送名额，超限时抛出 ClientException
     */
    private fun acquireSendQuota(mail: String, clientIp: String) {
        val today = LocalDate.now(ZONE).format(DateTimeFormatter.BASIC_ISO_DATE)
        val result = stringRedisTemplate.execute(
            SEND_SCRIPT,
            listOf(
                String.format(MAIL_CODE_COOLDOWN_KEY, mail),
                String.format(MAIL_CODE_IP_DAILY_KEY, today, clientIp),
                String.format(MAIL_CODE_GLOBAL_DAILY_KEY, today),
            ),
            properties.resendIntervalSeconds.toString(),
            properties.ipDailyLimit.toString(),
            properties.globalDailyLimit.toString(),
            DAILY_COUNTER_TTL_SECONDS.toString(),
        )
        when (result) {
            0L -> return
            1L -> throw ClientException(MAIL_CODE_TOO_FREQUENT)
            2L -> throw ClientException("今日获取验证码次数已达上限，请明天再试", MAIL_CODE_TOO_FREQUENT)
            else -> {
                logger.warn("邮箱验证码全站每日发送次数已达上限 {}", properties.globalDailyLimit)
                throw ClientException("今日验证码发送量已达上限，请明天再试", MAIL_CODE_TOO_FREQUENT)
            }
        }
    }

    private fun deliver(mail: String, code: String) {
        val sender = mailSenderProvider.ifAvailable
        if (sender == null) {
            logger.warn("未配置 spring.mail.host，邮箱验证码未发送，仅打印到日志: mail={}, code={}", mail, code)
            return
        }
        val message = SimpleMailMessage()
        message.from = properties.from.ifBlank { mailUsername }
        message.setTo(mail)
        message.subject = "【短链接】邮箱验证码"
        message.text = "您的邮箱验证码是：$code\n\n" +
            "验证码 ${properties.codeTtlSeconds / 60} 分钟内有效，请勿告诉他人。如果不是您本人操作，请忽略这封邮件。"
        sender.send(message)
    }

    private fun generateCode(): String = String.format("%06d", RANDOM.nextInt(1_000_000))

    private companion object {
        private val logger: Logger = LoggerFactory.getLogger(MailCodeServiceImpl::class.java)
        private val RANDOM = SecureRandom()
        private val ZONE: ZoneId = ZoneId.of("Asia/Shanghai")

        /** 每日计数 key 名里带日期，过期时间只要超过一天即可 */
        private const val DAILY_COUNTER_TTL_SECONDS = 2 * 24 * 3600L

        private val SEND_SCRIPT = script("lua/mail_code_send.lua")
        private val VERIFY_SCRIPT = script("lua/mail_code_verify.lua")

        private fun script(path: String): DefaultRedisScript<Long> = DefaultRedisScript<Long>().apply {
            setScriptSource(ResourceScriptSource(ClassPathResource(path)))
            resultType = Long::class.javaObjectType
        }
    }
}
