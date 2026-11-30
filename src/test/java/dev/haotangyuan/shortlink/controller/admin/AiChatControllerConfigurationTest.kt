package dev.haotangyuan.shortlink.controller.admin

import com.fasterxml.jackson.databind.ObjectMapper
import dev.haotangyuan.shortlink.service.AiSessionService
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import java.util.function.Supplier

class AiChatControllerConfigurationTest {

    private val contextRunner = ApplicationContextRunner()
        .withPropertyValues("short-link.ai.enabled=true")
        .withBean(AiSessionService::class.java, Supplier { mock(AiSessionService::class.java) })
        .withBean(ObjectMapper::class.java, Supplier { ObjectMapper() })
        .withUserConfiguration(AiChatController::class.java)

    @Test
    fun startsWithoutAgentWhenApiKeyIsMissing() {
        contextRunner.run { context ->
            assertThat(context).hasNotFailed()
            assertThat(context).hasSingleBean(AiChatController::class.java)
        }
    }
}
