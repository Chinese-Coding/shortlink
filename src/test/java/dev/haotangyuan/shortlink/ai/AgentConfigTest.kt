package dev.haotangyuan.shortlink.ai

import dev.haotangyuan.shortlink.ai.tool.InsightTools
import dev.haotangyuan.shortlink.ai.tool.StatsTools
import io.agentscope.core.ReActAgent
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.springframework.beans.factory.getBean
import org.springframework.boot.test.context.runner.ApplicationContextRunner

class AgentConfigTest {

    private val contextRunner = ApplicationContextRunner()
        .withPropertyValues(
            "short-link.ai.enabled=true",
            "short-link.ai.api-key=test-key",
            "short-link.ai.model-name=test-model",
            "short-link.ai.base-url=http://localhost",
            "short-link.ai.max-iters=2",
            "short-link.ai.enable-thinking=false"
        )
        .withBean(StatsTools::class.java, { mock(StatsTools::class.java) })
        .withBean(InsightTools::class.java, { mock(InsightTools::class.java) })
        .withUserConfiguration(AgentConfig::class.java)

    @Test
    fun createsAnIsolatedAgentForEachChatRequest() {
        contextRunner.run { context ->
            val first = context.getBean<ReActAgent>()
            val second = context.getBean<ReActAgent>()

            assertThat(first).isNotSameAs(second)
        }
    }
}
