package com.icecream.kwklasplus.manager

import java.net.URL
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadRedirectTest {
    @Test fun cookiesStayOnTheOriginalSchoolHost() {
        val origin = URL("https://klas.kw.ac.kr/file")
        assertTrue(isAllowedDownloadHop(origin, URL(origin, "/other")))
        for (url in listOf("http://klas.kw.ac.kr/file", "https://other.kw.ac.kr/file",
            "https://klas.kw.ac.kr:8443/file", "https://user@klas.kw.ac.kr/file", "https://example.com/")) {
            assertFalse(isAllowedDownloadHop(origin, URL(url)))
        }
    }
}
