package com.icecream.kwklasplus.core.bridge

import kotlin.test.Test
import kotlin.test.assertEquals

class KlasNativeBridgeWebContractTest {
    @Test
    fun activeWebAdapterMethodsAreSupportedByNativeBridgeV1() {
        val nativeMethods = LegacyBridgeCatalog.methods.values
            .flatten()
            .mapTo(mutableSetOf()) { it.name }

        assertEquals(emptySet(), activeWebMethods - nativeMethods)
    }

    private companion object {
        val activeWebMethods = setOf(
            "requestKlasApi", "readKlasApiChunk", "cancelKlasApi",
            "requestSearchData",
            "setSearchOverlayOpen",
            "openSearchBoard",
            "openSearchAgent",
            "takeSearchContext",
            "changeAppTheme",
            "closeWebViewBottomSheet",
            "completePageLoad",
            "evaluate",
            "evaluteKLASScript",
            "getAppLockSettings",
            "getSiriEnabled", "setSiriEnabled", "openSiriGuide",
            "getBoardPath",
            "openBoardList",
            "openBoardView",
            "openDateTimePicker",
            "openExternalLink",
            "openExternalPage",
            "openInKLAS",
            "openLectureActivity",
            "openLecturePlan",
            "openLecturePlanPage",
            "openLibraryQR",
            "openNoticeNotificationSettings",
            "openLibraryQRSettingsModal",
            "openOnlineLecture",
            "shareTimetableImage",
            "openNoticeSettings",
            "openOptionsMenu",
            "openPage",
            "openQRScan",
            "openWebViewBottomSheet",
            "openYearHakgiBottomSheet",
            "openYearHakgiSelectModal",
            "performHapticFeedback",
            "qrCheckIn",
            "receiveInitSpeed",
            "receivePlayerStates",
            "receiveVideoData",
            "receiveVideoURL",
            "reload",
            "requestIdCardQRValue",
            "requestOnlineLecture",
            "setAppLockEnabled",
            "setAppLockPassword",
            "setBiometricEnabled",
            "syncCalendar",
        )
    }
}
