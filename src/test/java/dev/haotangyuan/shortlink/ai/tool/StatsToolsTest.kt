package dev.haotangyuan.shortlink.ai.tool

import dev.haotangyuan.shortlink.common.biz.user.UserContext
import dev.haotangyuan.shortlink.service.GroupService
import dev.haotangyuan.shortlink.service.LinkService
import dev.haotangyuan.shortlink.service.LinkStatsService
import dev.haotangyuan.shortlink.vo.GroupVO
import io.agentscope.core.agent.RuntimeContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

class StatsToolsTest {

    @AfterEach
    fun clearUserContext() {
        UserContext.removeUser()
    }

    @Test
    fun toolCallsUseTheRuntimeContextUserWithoutLeakingThreadState() {
        val groupService = mock(GroupService::class.java)
        `when`(groupService.listGroup()).thenAnswer {
            assertTrue("alice" == UserContext.getUsername())
            val group = GroupVO()
            group.gid = "group-1"
            group.name = "默认分组"
            listOf(group)
        }
        val tools = StatsTools(
            mock(LinkStatsService::class.java),
            mock(LinkService::class.java),
            groupService
        )
        val context = RuntimeContext.builder()
            .userId("alice")
            .sessionId("session-1")
            .build()

        val result = tools.listGroups(context)

        assertTrue(result.contains("group-1"))
        assertNull(UserContext.getUsername())
    }
}
