package dev.haotangyuan.shortlink.service.impl

import dev.haotangyuan.shortlink.common.biz.user.UserContext
import dev.haotangyuan.shortlink.common.convention.exception.ClientException
import dev.haotangyuan.shortlink.dao.entity.AiSessionDO
import dev.haotangyuan.shortlink.dao.mapper.AiMessageMapper
import dev.haotangyuan.shortlink.dao.mapper.AiSessionMapper
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import dev.haotangyuan.shortlink.testsupport.MybatisPlusTestSupport
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.ArgumentMatchers.any
import org.mockito.Mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.mockito.junit.jupiter.MockitoExtension
import org.springframework.test.util.ReflectionTestUtils

@ExtendWith(MockitoExtension::class)
class AiSessionServiceImplTest {

    init {
        MybatisPlusTestSupport.initTableInfo()
    }

    @Mock
    private lateinit var aiSessionMapper: AiSessionMapper

    @Mock
    private lateinit var aiMessageMapper: AiMessageMapper

    private lateinit var service: AiSessionServiceImpl

    @BeforeEach
    fun setUp() {
        service = AiSessionServiceImpl(aiMessageMapper)
        ReflectionTestUtils.setField(service, "baseMapper", aiSessionMapper)
        UserContext.setUsername("alice")
    }

    @AfterEach
    fun tearDown() {
        UserContext.removeUser()
    }

    @Test
    fun rejectsExistingSessionOwnedByAnotherUser() {
        val existingSession = AiSessionDO.builder()
            .sessionId("shared-session")
            .username("bob")
            .build()
        `when`(aiSessionMapper.selectOne(any())).thenReturn(existingSession)

        assertThrows(ClientException::class.java) { service.getOrCreateSession("shared-session") }

        verify(aiSessionMapper, never()).insert(any(AiSessionDO::class.java))
    }
}
