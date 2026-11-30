package dev.haotangyuan.shortlink.service.impl

import dev.haotangyuan.shortlink.common.convention.exception.ClientException
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class UrlTitleServiceImplTest {

    private val service = UrlTitleServiceImpl()

    @Test
    fun rejectsBlankUrl() {
        assertThrows(ClientException::class.java) { service.getTitleByUrl(" ") }
    }

    @Test
    fun rejectsPrivateNetworkUrl() {
        assertThrows(ClientException::class.java) { service.getTitleByUrl("http://127.0.0.1:8068/actuator/health") }
    }
}
