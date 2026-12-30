package com.icecream.kwklasplus.core.academic

enum class WidgetDestination(val tab: String, val uri: String, val iosUri: String) {
    TIMETABLE("timetable", "klasplus://widget/timetable", "kwklasplus://widget/timetable"),
    CALENDAR("calendar", "klasplus://widget/calendar", "kwklasplus://widget/calendar"),
    DEADLINES("feed", "klasplus://widget/deadlines", "kwklasplus://widget/deadlines"),
    DDAY("dday", "klasplus://widget/dday", "kwklasplus://widget/dday");

    companion object {
        fun fromUri(uri: String?): WidgetDestination? =
            entries.firstOrNull { it.uri == uri || it.iosUri == uri }
    }
}
