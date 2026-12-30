package com.icecream.kwklasplus.core.academic

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
enum class DdaySourceKind {
    CALENDAR_EVENT,
    CUSTOM,
}

@Serializable
data class DdayItem(
    val id: String,
    val title: String,
    val targetDate: String,
    val source: DdaySourceKind,
    val calendarEventId: String? = null,
    val colorPreset: DdayColorPreset = DdayColorPreset.BURGUNDY,
    val customColorHex: String? = null,
)

data class DdayPresentation(
    val item: DdayItem,
    val daysRemaining: Int,
    val badgeText: String,
    val formattedDate: String,
    val statusText: String,
)

@Serializable
data class DdayWidgetStoreState(
    val schemaVersion: Int = 1,
    val owner: String = "",
    val customItems: List<DdayItem> = emptyList(),
    val primarySelection: DdayItem? = null,
    val androidBindings: Map<Int, DdayItem> = emptyMap(),
)

object DdayWidgetStoreCodec {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(state: DdayWidgetStoreState): String = json.encodeToString(state)

    fun decode(raw: String): DdayWidgetStoreState? = runCatching {
        json.decodeFromString<DdayWidgetStoreState>(raw)
    }.getOrNull()?.takeIf { it.schemaVersion == 1 }
}

object DdayPolicy {
    private val dateRegex = Regex("^([0-9]{4})-([0-9]{2})-([0-9]{2})$")

    fun daysBetween(todayYyyyMmDd: String, targetYyyyMmDd: String): Int? {
        val from = toEpochDay(todayYyyyMmDd) ?: return null
        val to = toEpochDay(targetYyyyMmDd) ?: return null
        return (to - from).toInt()
    }

    fun formatBadge(daysRemaining: Int): String = when {
        daysRemaining > 0 -> "D-$daysRemaining"
        daysRemaining == 0 -> "D-Day"
        else -> "D+${-daysRemaining}"
    }

    fun formatDate(yyyyMmDd: String): String {
        val match = dateRegex.matchEntire(yyyyMmDd.trim()) ?: return yyyyMmDd
        return "${match.groupValues[1]}.${match.groupValues[2]}.${match.groupValues[3]}"
    }

    fun present(item: DdayItem, todayYyyyMmDd: String): DdayPresentation? {
        val delta = daysBetween(todayYyyyMmDd, item.targetDate) ?: return null
        val status = when {
            delta > 0 -> "남음"
            delta == 0 -> "오늘"
            else -> "지남"
        }
        return DdayPresentation(
            item = item,
            daysRemaining = delta,
            badgeText = formatBadge(delta),
            formattedDate = formatDate(item.targetDate),
            statusText = status,
        )
    }

    /**
     * 캘린더 일정을 시작일 기준 D-Day 선택 항목으로 변환한다.
     * today가 주어지면 오늘 이후 다가오는 일정을 오름차순으로 먼저 배치하고, 지난 일정을 뒤에 내림차순으로 둔다.
     */
    fun selectableCalendarEvents(events: List<CalendarEvent>, today: String = ""): List<DdayItem> {
        val items = events.mapNotNull { event ->
            val startDate = event.start.take(10)
            if (toEpochDay(startDate) == null || event.title.isBlank()) return@mapNotNull null
            DdayItem(
                id = "calendar:${event.id}",
                title = event.title.trim(),
                targetDate = startDate,
                source = DdaySourceKind.CALENDAR_EVENT,
                calendarEventId = event.id,
                colorPreset = presetForCalendarEvent(event.kind, event.color, event.id),
                customColorHex = event.color.takeIf { Regex("^#[0-9a-fA-F]{6}$").matches(it) },
            )
        }.distinctBy { it.id }

        if (toEpochDay(today) == null) {
            return items.sortedWith(compareBy({ it.targetDate }, { it.title }))
        }
        val upcoming = items.filter { it.targetDate >= today }
            .sortedWith(compareBy({ it.targetDate }, { it.title }))
        val past = items.filter { it.targetDate < today }
            .sortedWith(compareByDescending<DdayItem> { it.targetDate }.thenBy { it.title })
        return upcoming + past
    }

    /**
     * 캘린더 일정 연동 D-Day가 최신 스냅샷에 존재하면 제목과 시작일을 동기화한다.
     * 다른 월로 넘어가 스냅샷에서 보이지 않더라도 기존 저장 정보를 유지한다.
     */
    fun resolveSelection(selected: DdayItem, calendarEvents: List<CalendarEvent>?): DdayItem {
        if (selected.source != DdaySourceKind.CALENDAR_EVENT) return selected
        val match = calendarEvents?.firstOrNull { it.id == selected.calendarEventId } ?: return selected
        val startDate = match.start.take(10)
        if (toEpochDay(startDate) == null || match.title.isBlank()) return selected
        return selected.copy(
            title = match.title.trim(),
            targetDate = startDate,
        )
    }

    fun isValidDate(yyyyMmDd: String): Boolean = toEpochDay(yyyyMmDd) != null

    fun createCustom(
        id: String,
        title: String,
        targetDate: String,
        colorPreset: DdayColorPreset = DdayColorPreset.BURGUNDY,
    ): DdayItem? {
        val cleanTitle = title.trim().take(60)
        val cleanDate = targetDate.trim()
        if (cleanTitle.isEmpty() || !isValidDate(cleanDate)) return null
        return DdayItem(
            id = id.ifBlank { "custom:$cleanDate:${cleanTitle.hashCode()}" },
            title = cleanTitle,
            targetDate = cleanDate,
            source = DdaySourceKind.CUSTOM,
            calendarEventId = null,
            colorPreset = colorPreset,
        )
    }

    fun clearAccountBound(state: DdayWidgetStoreState, nextOwner: String): DdayWidgetStoreState {
        if (state.owner == nextOwner && nextOwner.isNotBlank()) return state
        return state.copy(
            owner = nextOwner,
            primarySelection = state.primarySelection?.takeIf { it.source == DdaySourceKind.CUSTOM },
            androidBindings = state.androidBindings.filterValues { it.source == DdaySourceKind.CUSTOM },
        )
    }

    private fun presetForCalendarEvent(kind: String, colorHex: String, seed: String): DdayColorPreset = when (kind.trim()) {
        "학사일정" -> DdayColorPreset.BURGUNDY
        "과제" -> DdayColorPreset.COBALT
        else -> {
            val presets = listOf(DdayColorPreset.BURGUNDY, DdayColorPreset.AMBER, DdayColorPreset.COBALT, DdayColorPreset.INDIGO, DdayColorPreset.EMERALD)
            presets[((colorHex.ifBlank { seed }).hashCode() and Int.MAX_VALUE) % presets.size]
        }
    }

    internal fun toEpochDay(yyyyMmDd: String): Long? {
        val match = dateRegex.matchEntire(yyyyMmDd.trim()) ?: return null
        val year = match.groupValues[1].toInt()
        val month = match.groupValues[2].toInt()
        val day = match.groupValues[3].toInt()
        if (year !in 1970..2200 || month !in 1..12 || day !in 1..daysInMonth(year, month)) return null
        val y = if (month <= 2) year - 1L else year.toLong()
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val m = month.toLong()
        val doy = (153 * (m + (if (m > 2) -3 else 9)) + 2) / 5 + day - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097 + doe - 719468
    }

    private fun daysInMonth(year: Int, month: Int): Int = when (month) {
        2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }
}
