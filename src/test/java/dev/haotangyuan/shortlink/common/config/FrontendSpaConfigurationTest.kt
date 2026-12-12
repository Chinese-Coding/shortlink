package dev.haotangyuan.shortlink.common.config

import org.junit.jupiter.api.Test
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.handler
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.test.web.servlet.setup.StandaloneMockMvcBuilder
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RestController

class FrontendSpaConfigurationTest {

    @Test
    fun forwardsAppRoutesToSpaIndex() {
        val mockMvc = mockMvc()

        mockMvc.perform(get("/app")).andExpect(forwardedUrl("/app/index.html"))
        mockMvc.perform(get("/app/")).andExpect(forwardedUrl("/app/index.html"))
        mockMvc.perform(get("/app/tokens")).andExpect(forwardedUrl("/app/index.html"))
        mockMvc.perform(get("/app/settings/tokens")).andExpect(forwardedUrl("/app/index.html"))
    }

    @Test
    fun doesNotForwardRootShortUri() {
        mockMvc().perform(get("/abc123"))
            .andExpect(status().isOk())
            .andExpect(handler().methodName("shortUri"))
    }

    @Test
    fun doesNotForwardAppStaticAssets() {
        mockMvc().perform(get("/app/assets/main.js")).andExpect(status().isNotFound())
    }

    private fun mockMvc(): MockMvc {
        val configuration = FrontendSpaConfiguration()
        return MockMvcBuilders.standaloneSetup(ShortUriController())
            .addFilters<StandaloneMockMvcBuilder>(requireNotNull(configuration.frontendSpaForwardFilter().filter))
            .build()
    }

    @RestController
    class ShortUriController {

        @GetMapping("/{shortUri}")
        fun shortUri(@PathVariable shortUri: String): String = "shortUri"
    }
}
