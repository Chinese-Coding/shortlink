package dev.haotangyuan.shortlink.service.impl

import dev.haotangyuan.shortlink.common.config.MailVerifyProperties
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.MAIL_CODE_COOLDOWN_KEY
import dev.haotangyuan.shortlink.common.constant.RedisKeyConstant.Companion.MAIL_CODE_KEY
import dev.haotangyuan.shortlink.common.convention.errorcode.BaseErrorCode
import dev.haotangyuan.shortlink.common.convention.exception.ClientException
import dev.haotangyuan.shortlink.common.convention.exception.ServiceException
import dev.haotangyuan.shortlink.dao.mapper.UserMapper
import dev.haotangyuan.shortlink.testsupport.MybatisPlusTestSupport
import dev.haotangyuan.shortlink.toolkit.MailAddressUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.anyString
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.doThrow
import org.mockito.Mockito.RETURNS_DEFAULTS
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.ObjectProvider
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.ValueOperations
import org.springframework.mail.MailSendException
import org.springframework.mail.SimpleMailMessage
import org.springframework.mail.javamail.JavaMailSender
import java.util.concurrent.TimeUnit

class MailCodeServiceImplTest {

    init {
        MybatisPlusTestSupport.initTableInfo()
    }

    /** 频率检查脚本（发送）和校验脚本的返回值 */
    private var scriptResult: Long? = 0L

    @Suppress("UNCHECKED_CAST")
    private val valueOps = mock(ValueOperations::class.java) as ValueOperations<String, String>

    // execute 是 Lua 脚本调用，参数是变长数组，用 Answer 统一返回 scriptResult，比参数匹配器简单
    private val redis: StringRedisTemplate = mock(StringRedisTemplate::class.java) { invocation ->
        when (invocation.method.name) {
            "execute" -> scriptResult
            "opsForValue" -> valueOps
            else -> RETURNS_DEFAULTS.answer(invocation)
        }
    }
    private val userMapper = mock(UserMapper::class.java)
    private val mailSender = mock(JavaMailSender::class.java)

    @Suppress("UNCHECKED_CAST")
    private fun service(enable: Boolean = true, sender: JavaMailSender? = mailSender): MailCodeServiceImpl {
        val provider = mock(ObjectProvider::class.java) as ObjectProvider<JavaMailSender>
        `when`(provider.ifAvailable).thenReturn(sender)
        val properties = MailVerifyProperties().apply { this.enable = enable }
        return MailCodeServiceImpl(redis, userMapper, properties, provider)
    }

    private fun scriptReturns(result: Long) {
        scriptResult = result
    }

    @Test
    fun normalizeTrimsAndLowercases() {
        assertEquals("alice@example.com", MailAddressUtil.normalize("  Alice@Example.COM "))
        assertEquals(null, MailAddressUtil.normalize("   "))
        assertTrue(MailAddressUtil.isValid("alice@example.com"))
        assertFalse(MailAddressUtil.isValid("not-a-mail"))
    }

    @Test
    fun sendIsRejectedWhenDisabled() {
        assertThrows(ClientException::class.java) { service(enable = false).sendMailCode("a@b.com", "1.1.1.1") }
        verify(mailSender, never()).send(any(SimpleMailMessage::class.java))
    }

    @Test
    fun sendRejectsInvalidMail() {
        val ex = assertThrows(ClientException::class.java) { service().sendMailCode("bad", "1.1.1.1") }
        assertEquals(BaseErrorCode.MAIL_VERIFY_ERROR.code(), ex.errorCode)
    }

    @Test
    fun sendRejectsRegisteredMail() {
        `when`(userMapper.selectCount(any())).thenReturn(1L)
        val ex = assertThrows(ClientException::class.java) { service().sendMailCode("a@b.com", "1.1.1.1") }
        assertEquals(BaseErrorCode.MAIL_EXIST_ERROR.code(), ex.errorCode)
    }

    @Test
    fun sendRejectsWhenQuotaExceeded() {
        `when`(userMapper.selectCount(any())).thenReturn(0L)
        for (result in listOf(1L, 2L, 3L)) {
            scriptReturns(result)
            val ex = assertThrows(ClientException::class.java) { service().sendMailCode("a@b.com", "1.1.1.1") }
            assertEquals(BaseErrorCode.MAIL_CODE_TOO_FREQUENT.code(), ex.errorCode)
        }
        verify(mailSender, never()).send(any(SimpleMailMessage::class.java))
    }

    @Test
    fun sendStoresSixDigitCodeAndMailsIt() {
        `when`(userMapper.selectCount(any())).thenReturn(0L)
        scriptReturns(0L)

        service().sendMailCode(" A@B.com ", "1.1.1.1")

        val codeCaptor = ArgumentCaptor.forClass(String::class.java)
        verify(valueOps).set(eq(String.format(MAIL_CODE_KEY, "a@b.com")), codeCaptor.capture(), eq(300L), eq(TimeUnit.SECONDS))
        assertTrue(codeCaptor.value.matches(Regex("\\d{6}")))
        val mailCaptor = ArgumentCaptor.forClass(SimpleMailMessage::class.java)
        verify(mailSender).send(mailCaptor.capture())
        assertEquals("a@b.com", mailCaptor.value.to!!.single())
        assertTrue(mailCaptor.value.text!!.contains(codeCaptor.value))
    }

    @Test
    fun sendWithoutMailSenderOnlyLogs() {
        `when`(userMapper.selectCount(any())).thenReturn(0L)
        scriptReturns(0L)
        service(sender = null).sendMailCode("a@b.com", "1.1.1.1")
        verify(valueOps).set(eq(String.format(MAIL_CODE_KEY, "a@b.com")), anyString(), anyLong(), eq(TimeUnit.SECONDS))
    }

    @Test
    fun deliveryFailureRevokesCodeAndCooldown() {
        `when`(userMapper.selectCount(any())).thenReturn(0L)
        scriptReturns(0L)
        doThrow(MailSendException("smtp down")).`when`(mailSender).send(any(SimpleMailMessage::class.java))

        assertThrows(ServiceException::class.java) { service().sendMailCode("a@b.com", "1.1.1.1") }

        verify(redis).delete(
            listOf(String.format(MAIL_CODE_KEY, "a@b.com"), String.format(MAIL_CODE_COOLDOWN_KEY, "a@b.com")),
        )
    }

    @Test
    fun verifyMapsScriptResults() {
        val service = service()
        scriptReturns(1L)
        service.verifyMailCode("a@b.com", " 123456 ")

        for (result in listOf(0L, -1L, -2L)) {
            scriptReturns(result)
            val ex = assertThrows(ClientException::class.java) { service.verifyMailCode("a@b.com", "123456") }
            assertEquals(BaseErrorCode.MAIL_CODE_ERROR.code(), ex.errorCode)
        }
    }

    @Test
    fun verifyRequiresCode() {
        assertThrows(ClientException::class.java) { service().verifyMailCode("a@b.com", "  ") }
    }
}
