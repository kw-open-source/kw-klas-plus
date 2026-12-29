package com.icecream.kwklasplus.core.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ExternalNavigationPolicyTest {
    private val policy = ExternalNavigationPolicy()

    @Test
    fun allowsHttpAndHttpsDestinations() {
        assertEquals(
            ExternalNavigationResolution.Allowed(ExternalDestination.Web("https://klas.kw.ac.kr/path?q=1")),
            policy.resolve("https://klas.kw.ac.kr/path?q=1"),
        )
        assertEquals(
            ExternalNavigationResolution.Allowed(ExternalDestination.Web("http://example.com")),
            policy.resolve("http://example.com"),
        )
    }

    @Test
    fun mapsMailAndTelephoneDestinations() {
        assertEquals(
            ExternalNavigationResolution.Allowed(ExternalDestination.Email("help@example.com")),
            policy.resolve("mailto:help@example.com"),
        )
        assertEquals(
            ExternalNavigationResolution.Allowed(ExternalDestination.Telephone("+82 2-123-4567")),
            policy.resolve("tel:+82 2-123-4567"),
        )
    }

    @Test
    fun rejectsUnsupportedOrAmbiguousValues() {
        listOf(
            "javascript:alert(1)",
            "intent://settings",
            "file:///data/local/file",
            "https:klas.kw.ac.kr",
            "https://user@example.com",
            " https://example.com",
            "https://example.com\njavascript:alert(1)",
            "mailto:not-an-address",
            "tel:*123#",
        ).forEach { assertIs<ExternalNavigationResolution.Rejected>(policy.resolve(it)) }
    }

    @Test
    fun androidLinksRequireOptInAndValidatedPayloads() {
        val android = ExternalNavigationPolicy(allowAndroidLinks = true)
        for (url in listOf("sms:+82-10-1234", "geo:-37.5,127", "geo:0,0?q=%EA%B4%91%EC%9A%B4%EB%8C%80")) {
            assertIs<ExternalNavigationResolution.Rejected>(ExternalNavigationPolicy().resolve(url))
            assertIs<ExternalNavigationResolution.Allowed>(android.resolve(url))
        }
        for (url in listOf("sms:", "sms:123?body=x", "sms:1%0a", "geo:91,0", "geo:0,-181", "geo:0,0?q=",
            "geo:0,0?q=x%0a", "geo:0,0?q=y&z=3", "geo:NaN,0", "geo:0,0?x=a")) {
            assertIs<ExternalNavigationResolution.Rejected>(android.resolve(url))
        }
    }

    @Test
    fun rejectsOversizedValue() {
        assertIs<ExternalNavigationResolution.Rejected>(
            ExternalNavigationPolicy(maximumLength = 16).resolve("https://example.com"),
        )
    }
}
