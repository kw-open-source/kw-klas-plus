package com.icecream.kwklasplus.core.bridge

import com.icecream.kwklasplus.core.legacy.KlasUrls
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BridgeValidatorTest {
    @Test
    fun trustedUrlRequiresExactHttpsOrigin() {
        val policy = TrustedOriginPolicy()

        assertTrue(policy.isTrustedUrl("https://klas.kw.ac.kr/std/page"))
        assertTrue(policy.isTrustedUrl("https://KLASPLUS.YUNTAE.IN/feed"))
        assertTrue(policy.isTrustedUrl("${KlasUrls.KLAS_PLUS_BASE}/feed"))
        assertFalse(policy.isTrustedUrl("http://klas.kw.ac.kr/std/page"))
        assertFalse(policy.isTrustedUrl("http://100.105.14.118:3001/feed"))
        assertFalse(policy.isTrustedUrl("http://100.105.14.118:3000.evil.example/feed"))
        assertFalse(policy.isTrustedUrl("https://klas.kw.ac.kr.evil.example/std/page"))
        assertFalse(policy.isTrustedUrl("https://klas.kw.ac.kr@evil.example/std/page"))
        assertFalse(policy.isTrustedUrl("https://klas.kw.ac.kr:443/std/page"))
    }

    @Test
    fun klasContentPolicyAcceptsOnlyHttpsKwHostFamily() {
        val policy = KlasContentOriginPolicy()
        for (host in listOf("other.test\\.kw.ac.kr", "other%2f.kw.ac.kr", ".kw.ac.kr", "a..kw.ac.kr")) {
            assertFalse(policy.isTrustedUrl("https://$host/path"))
        }
        for (origin in listOf("https://KW.AC.KR", "https://kw.ac.kr/")) {
            assertEquals(BridgeRejection.UNTRUSTED_ORIGIN,
                validator.validateContext(BridgeContext(BridgeSurface.VIDEO, origin, true, 0)))
        }

        assertTrue(policy.isTrustedUrl("https://vod.kw.ac.kr/player/content"))
        assertTrue(policy.isTrustedUrl("https://klas.kw.ac.kr/player"))
        assertTrue(policy.isTrustedUrl("https://kw.ac.kr/"))
        assertTrue(policy.isTrustedVideoUrl("https://vod.kw.ac.kr/player/content"))
        assertFalse(policy.isTrustedVideoUrl("https://kw.ac.kr/"))
        assertFalse(policy.isTrustedUrl("http://vod.kw.ac.kr/player"))
        assertFalse(policy.isTrustedUrl("https://vod.kw.ac.kr.evil.example/player"))
        assertFalse(policy.isTrustedUrl("https://evil.example/?next=vod.kw.ac.kr"))
        assertFalse(policy.isTrustedUrl("https://vod.kw.ac.kr:443/player"))
    }

    private val validator = BridgeValidator()

    @Test
    fun siriSettingsOnlyAcceptTrustedSettingsBooleans() {
        val guide = request("openSiriGuide")
        val trusted = context(BridgeSurface.SETTINGS)
        assertIs<BridgeValidationResult.Accepted>(validator.validate(guide, trusted))
        assertIs<BridgeValidationResult.Rejected>(validator.validate(guide, trusted.copy(isMainFrame = false)))
        assertIs<BridgeValidationResult.Rejected>(validator.validate(guide, trusted.copy(origin = KlasUrls.KLAS_BASE)))
        assertIs<BridgeValidationResult.Rejected>(validator.validate(guide, context(BridgeSurface.HOME)))
        assertIs<BridgeValidationResult.Rejected>(validator.validate(request("openSiriGuide", BridgeValue.BooleanValue(true)), trusted))
        val set = request("setSiriEnabled", BridgeValue.BooleanValue(true))
        val settings = context(BridgeSurface.SETTINGS)
        assertIs<BridgeValidationResult.Accepted>(validator.validate(set, settings))
        assertIs<BridgeValidationResult.Rejected>(validator.validate(set, settings.copy(isMainFrame = false)))
        assertIs<BridgeValidationResult.Rejected>(validator.validate(set, settings.copy(origin = KlasUrls.KLAS_BASE)))
        assertIs<BridgeValidationResult.Rejected>(validator.validate(set, context(BridgeSurface.HOME)))
        assertIs<BridgeValidationResult.Rejected>(validator.validate(request("setSiriEnabled", BridgeValue.Text("true")), settings))
    }

    @Test
    fun catalogCapturesEveryLegacyMethodSignature() {
        assertEquals(100, LegacyBridgeCatalog.methods.values.sumOf { it.size })
        assertEquals(100, BridgeMethodId.entries.size)
        assertTrue(LegacyBridgeCatalog.methods.all { (surface, methods) ->
            methods.all { BridgeMethodId.from(surface, it.name) != null }
        })
        assertTrue(LegacyBridgeCatalog.methods.values.all { methods ->
            methods.distinctBy { it.name }.size == methods.size
        })

        val typoContract = LegacyBridgeCatalog.find(BridgeSurface.LECTURE, "evaluteKLASScript")
        assertNotNull(typoContract)
        assertEquals(listOf(BridgeArgumentType.STRING), typoContract.arguments)

        val synchronousContract = LegacyBridgeCatalog.find(BridgeSurface.SETTINGS, "getAppLockSettings")
        assertNotNull(synchronousContract)
        assertTrue(synchronousContract.synchronousReturn)
    }

    @Test
    fun reminderMethodsAreRestrictedToAppOriginAndMainFrame() {
        val r=request("getNotificationCapabilities")
        assertIs<BridgeValidationResult.Accepted>(validator.validate(r,context(BridgeSurface.HOME)))
        assertEquals(BridgeValidationResult.Rejected(BridgeRejection.UNTRUSTED_ORIGIN),validator.validate(r,context(BridgeSurface.HOME,origin="https://klas.kw.ac.kr")))
        assertEquals(BridgeValidationResult.Rejected(BridgeRejection.NOT_MAIN_FRAME),validator.validate(r,context(BridgeSurface.HOME,isMainFrame=false)))
        assertEquals(BridgeValidationResult.Rejected(BridgeRejection.UNKNOWN_METHOD),validator.validate(request("setCalendarReminder",BridgeValue.Text("{}")),context(BridgeSurface.SETTINGS)))
    }

    @Test
    fun evaluteKlasScriptIsRestrictedToProductOriginAndMainFrame() {
        val command = request("evaluteKLASScript", BridgeValue.Text("appModule.goLctrum('2026,1','SUBJ');"))
        assertIs<BridgeValidationResult.Accepted>(validator.validate(command, context(BridgeSurface.LECTURE)))
        assertIs<BridgeValidationResult.Accepted>(
            validator.validate(command, context(BridgeSurface.LECTURE, origin = KlasUrls.KLAS_PLUS_BASE)),
        )
        assertEquals(
            BridgeValidationResult.Rejected(BridgeRejection.UNTRUSTED_ORIGIN),
            validator.validate(command, context(BridgeSurface.LECTURE, origin = "https://klas.kw.ac.kr")),
        )
        assertEquals(
            BridgeValidationResult.Rejected(BridgeRejection.UNTRUSTED_ORIGIN),
            validator.validate(command, context(BridgeSurface.LECTURE, origin = "https://evil.example")),
        )
        assertEquals(
            BridgeValidationResult.Rejected(BridgeRejection.NOT_MAIN_FRAME),
            validator.validate(command, context(BridgeSurface.LECTURE, isMainFrame = false)),
        )
    }

    @Test
    fun timetableImageSharingIsOnlyAvailableToTheProductHomeFrame() {
        val command = request("shareTimetableImage")
        assertIs<BridgeValidationResult.Accepted>(validator.validate(command, context(BridgeSurface.HOME)))
        assertIs<BridgeValidationResult.Rejected>(validator.validate(command, context(BridgeSurface.SETTINGS)))
        assertIs<BridgeValidationResult.Rejected>(validator.validate(command, context(BridgeSurface.HOME, origin = "https://klas.kw.ac.kr")))
        assertIs<BridgeValidationResult.Rejected>(validator.validate(command, context(BridgeSurface.HOME, isMainFrame = false)))
        assertIs<BridgeValidationResult.Rejected>(validator.validate(request("shareTimetableImage", BridgeValue.Text("image")), context(BridgeSurface.HOME)))
    }

    @Test
    fun noticeKeywordRequiresTrustedHomeFrame() {
        val command = request("openNoticeSettings", BridgeValue.Text("장학"))
        assertIs<BridgeValidationResult.Accepted>(validator.validate(command, context(BridgeSurface.HOME)))
        assertEquals(
            BridgeValidationResult.Rejected(BridgeRejection.UNTRUSTED_ORIGIN),
            validator.validate(command, context(BridgeSurface.HOME, origin = "https://klas.kw.ac.kr")),
        )
        assertEquals(
            BridgeValidationResult.Rejected(BridgeRejection.NOT_MAIN_FRAME),
            validator.validate(command, context(BridgeSurface.HOME, isMainFrame = false)),
        )
    }

    @Test
    fun rejectsRemovedWebViewModalBridge() {
        val result = validator.validate(
            request("openCustomBottomSheet", BridgeValue.Text("/modal")),
            context(BridgeSurface.HOME),
        )

        assertEquals(
            BridgeValidationResult.Rejected(BridgeRejection.UNKNOWN_METHOD),
            result,
        )
    }

    @Test
    fun rejectsUnknownMethodAndWrongArgumentType() {
        val unknown = validator.validate(request("missingMethod"), context(BridgeSurface.HOME))
        val wrongType = validator.validate(
            request("setAppLockEnabled", BridgeValue.Text("true")),
            context(BridgeSurface.SETTINGS),
        )

        assertEquals(BridgeValidationResult.Rejected(BridgeRejection.UNKNOWN_METHOD), unknown)
        assertEquals(BridgeValidationResult.Rejected(BridgeRejection.INVALID_ARGUMENT_TYPE), wrongType)
    }

    @Test
    fun rejectsExternalOriginSubframeAndOversizedPayload() {
        val request = request("completePageLoad")

        assertEquals(
            BridgeValidationResult.Rejected(BridgeRejection.UNTRUSTED_ORIGIN),
            validator.validate(request, context(BridgeSurface.HOME, origin = "https://evil.example")),
        )
        assertEquals(
            BridgeValidationResult.Rejected(BridgeRejection.NOT_MAIN_FRAME),
            validator.validate(request, context(BridgeSurface.HOME, isMainFrame = false)),
        )
        assertEquals(
            BridgeValidationResult.Rejected(BridgeRejection.PAYLOAD_TOO_LARGE),
            validator.validate(request, context(BridgeSurface.HOME, payloadSizeBytes = 65_537)),
        )
    }

    @Test
    fun originMatchingIsExact() {
        val policy = TrustedOriginPolicy()

        assertTrue(policy.isTrusted("https://klas.kw.ac.kr"))
        assertTrue(policy.isTrusted(KlasUrls.KLAS_PLUS_BASE))
        assertTrue(!policy.isTrusted("http://klas.kw.ac.kr"))
        assertTrue(!policy.isTrusted("https://klas.kw.ac.kr.evil.example"))
        assertIs<BridgeValidationResult.Accepted>(
            validator.validate(
                request("completePageLoad"),
                context(BridgeSurface.HOME, origin = KlasUrls.KLAS_PLUS_BASE),
            ),
        )
    }

    @Test
    fun videoBridgeAcceptsOnlyHttpsKwSubdomains() {
        val request = BridgeRequest(
            version = BridgeValidator.CURRENT_VERSION,
            id = "video-state-1",
            method = "receiveInitSpeed",
            arguments = listOf(BridgeValue.Text("1.0")),
        )

        assertTrue(
            validator.validate(
                request,
                BridgeContext(BridgeSurface.VIDEO, "https://vod.kw.ac.kr", true, 100),
            ) is BridgeValidationResult.Accepted,
        )
        listOf(
            "https://kw.ac.kr",
            "http://vod.kw.ac.kr",
            "https://vod.kw.ac.kr.evil.example",
            "https://vod.kw.ac.kr:443",
        ).forEach { origin ->
            assertEquals(
                BridgeValidationResult.Rejected(BridgeRejection.UNTRUSTED_ORIGIN),
                validator.validate(
                    request,
                    BridgeContext(BridgeSurface.VIDEO, origin, true, 100),
                ),
            )
        }
    }

    private fun request(method: String, vararg arguments: BridgeValue) = BridgeRequest(
        version = BridgeValidator.CURRENT_VERSION,
        id = "request-1",
        method = method,
        arguments = arguments.toList(),
    )

    private fun context(
        surface: BridgeSurface,
        origin: String = "https://klasplus.yuntae.in",
        isMainFrame: Boolean = true,
        payloadSizeBytes: Int = 128,
    ) = BridgeContext(surface, origin, isMainFrame, payloadSizeBytes)
}
