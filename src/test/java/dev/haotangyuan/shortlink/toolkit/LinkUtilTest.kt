package dev.haotangyuan.shortlink.toolkit

import jakarta.servlet.http.HttpServletRequest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`

class LinkUtilTest {

    @Test
    fun missingUserAgentIsReportedAsUnknown() {
        val request = mock(HttpServletRequest::class.java)

        assertEquals("Unknown", LinkUtil.getOs(request))
        assertEquals("Unknown", LinkUtil.getBrowser(request))
        assertEquals("Unknown", LinkUtil.getDevice(request))
    }

    @Test
    fun mobileOperatingSystemsAreDetectedBeforeDesktopMarkers() {
        val androidRequest = requestWithUserAgent(
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 Chrome/125.0 Mobile Safari/537.36"
        )
        val iosRequest = requestWithUserAgent(
            "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 Mobile/15E148 Safari/604.1"
        )

        assertEquals("Android", LinkUtil.getOs(androidRequest))
        assertEquals("iOS", LinkUtil.getOs(iosRequest))
    }

    @Test
    fun operaIsDetectedBeforeItsChromeCompatibilityMarker() {
        val request = requestWithUserAgent(
            "Mozilla/5.0 AppleWebKit/537.36 Chrome/125.0 Safari/537.36 OPR/111.0"
        )

        assertEquals("Opera", LinkUtil.getBrowser(request))
    }

    @Test
    fun privateAndNonHttpUrlsAreNotSafeForServerSideFetching() {
        assertFalse(LinkUtil.isSafePublicHttpUrl("http://127.0.0.1/internal"))
        assertFalse(LinkUtil.isSafePublicHttpUrl("http://localhost/internal"))
        assertFalse(LinkUtil.isSafePublicHttpUrl("file:///etc/passwd"))
        assertFalse(LinkUtil.isPublicHttpUrl("javascript://github.com/payload"))
    }

    private fun requestWithUserAgent(userAgent: String): HttpServletRequest {
        val request = mock(HttpServletRequest::class.java)
        `when`(request.getHeader("User-Agent")).thenReturn(userAgent)
        return request
    }
}
