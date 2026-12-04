package dev.haotangyuan.shortlink.ai

import dev.haotangyuan.shortlink.ai.tool.InsightTools
import dev.haotangyuan.shortlink.ai.tool.StatsTools
import io.agentscope.core.ReActAgent
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import java.util.function.Supplier

class AgentConfigTest {

    private val contextRunner = ApplicationContextRunner()
        .withPropertyValues(
            "short-link.ai.enabled=true",
            "short-link.ai.api-key=test-key",
            "short-link.ai.model-name=test-model",
            "short-link.ai.base-url=http://localhost",
            "short-link.ai.max-iters=2"
        )
        .withBean(StatsTools::class.java, Supplier { mock(StatsTools::class.java) })
        .withBean(InsightTools::class.java, Supplier { mock(InsightTools::class.java) })
        .withUserConfiguration(AgentConfig::class.java)

    @Test
    fun createsAnIsolatedAgentForEachChatRequest() {
        contextRunner.run { context ->
            val first = context.getBean(ReActAgent::class.java)
            val second = context.getBean(ReActAgent::class.java)

            assertThat(first).isNotSameAs(second)
        }
    }
}
