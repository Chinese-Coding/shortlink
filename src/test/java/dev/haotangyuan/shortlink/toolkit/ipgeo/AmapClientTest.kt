package dev.haotangyuan.shortlink.toolkit.ipgeo

import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test
import java.io.IOException
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets

class AmapClientTest {

    @Test
    @Throws(IOException::class)
    fun bindsSuccessfulProviderResponse() {
        val responseBody = """
                {"status":"1","province":" 北京市 ","city":"北京市","adcode":"110000"}
                """.trimIndent().plus("\n").toByteArray(StandardCharsets.UTF_8)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/ip") { exchange ->
            exchange.sendResponseHeaders(200, responseBody.size.toLong())
            exchange.responseBody.use { body ->
                body.write(responseBody)
            }
        }
        server.start()

        try {
            val endpoint = "http://127.0.0.1:" + server.address.port + "/ip"
            val result = AmapClient("test-key", endpoint, 1000).query("1.1.1.1")

            assertEquals("中国", result.country)
            assertEquals("北京市", result.province)
            assertEquals("北京市", result.city)
            assertEquals("110000", result.adcode)
        } finally {
            server.stop(0)
        }
    }

    @Test
    @Throws(IOException::class)
    fun returnsUnknownGeoInfoWhenProviderRejectsRequest() {
        val responseBody = """
                {"status":"0","info":"INVALID_USER_KEY"}
                """.trimIndent().plus("\n").toByteArray(StandardCharsets.UTF_8)
        val server = HttpServer.create(InetSocketAddress(0), 0)
        server.createContext("/ip") { exchange ->
            exchange.sendResponseHeaders(200, responseBody.size.toLong())
            exchange.responseBody.write(responseBody)
            exchange.close()
        }
        server.start()

        try {
            val endpoint = "http://127.0.0.1:" + server.address.port + "/ip"
            val result = AmapClient("invalid-key", endpoint, 1000).query("1.1.1.1")

            assertNotNull(result)
            assertEquals("Unknown", result.province)
            assertEquals("Unknown", result.city)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun returnsUnknownGeoInfoWhenProviderIsUnavailable() {
        val result = AmapClient("key", "http://127.0.0.1:1/ip", 100).query("1.1.1.1")

        assertNotNull(result)
        assertEquals("Unknown", result.country)
        assertEquals("Unknown", result.city)
    }
}
