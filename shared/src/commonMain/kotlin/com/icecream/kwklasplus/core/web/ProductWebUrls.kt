package com.icecream.kwklasplus.core.web

import com.icecream.kwklasplus.core.legacy.KlasUrls
import io.ktor.http.encodeURLParameter

object ProductWebUrls {
    fun homeTab(tab: String, yearHakgi: String): String = when (tab) {
        "timetable" -> "${KlasUrls.KLAS_PLUS_BASE}/timetableTab?yearHakgi=${yearHakgi.encodeURLParameter().replace("%2C", ",")}"
        "calendar" -> "${KlasUrls.KLAS_PLUS_BASE}/calendar?yearHakgi=${yearHakgi.encodeURLParameter().replace("%2C", ",")}"
        "notice" -> "${KlasUrls.KLAS_PLUS_BASE}/notice"
        "menu" -> "${KlasUrls.KLAS_PLUS_BASE}/profile"
        else -> "${KlasUrls.KLAS_PLUS_BASE}/feed?yearHakgi=${yearHakgi.encodeURLParameter().replace("%2C", ",")}"
    }

    fun scheduleEntry(mode: String, yearHakgi: String): String {
        require(mode == "calendar" || mode == "timetable")
        return homeTab("timetable", yearHakgi) + "&mode=$mode"
    }

    fun boardList(title: String): String = "${KlasUrls.KLAS_PLUS_BASE}/boardList?title=${title.encodeURLParameter()}"

    fun boardView(boardNumber: String, masterNumber: String): String =
        "${KlasUrls.KLAS_PLUS_BASE}/boardView?boardNo=${boardNumber.encodeURLParameter()}" +
            "&masterNo=${masterNumber.encodeURLParameter()}"

    fun task(path: String): String? {
        if (!path.startsWith('/') || path.startsWith("//") || '\\' in path || path.any(Char::isISOControl)) return null
        return KlasUrls.KLAS_BASE + path
    }

    fun notReady(): String = "${KlasUrls.KLAS_PLUS_BASE}/notReady"
}
