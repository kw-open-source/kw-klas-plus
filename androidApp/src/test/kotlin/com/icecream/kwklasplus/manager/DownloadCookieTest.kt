package com.icecream.kwklasplus.manager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadCookieTest {
    @Test fun readsCookiesForTheExactSchoolDownloadUrl() {
        val url = "https://klas.kw.ac.kr/file?id=1"
        assertEquals("SESSION=test", downloadCookieHeader(url) {
            assertEquals(url, it)
            "SESSION=test"
        })
        assertNull(downloadCookieHeader(url) { " " })
        assertNull(downloadCookieHeader(url) { "a=b\r\nOther: value" })
    }

    @Test fun skipsCookieLookupForUntrustedUrls() {
        for (url in listOf(
            "http://klas.kw.ac.kr/file",
            "https://klas.kw.ac.kr:8443/file",
            "https://user@klas.kw.ac.kr/file",
            "https://klas.kw.ac.kr.example.com/file",
            "https://example.com/",
        )) {
            assertNull(downloadCookieHeader(url) { error("Unexpected cookie lookup") })
        }
    }
}
