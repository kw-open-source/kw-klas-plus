package com.icecream.kwklasplus.core.academic

import com.icecream.kwklasplus.core.notification.ReminderTime
import kotlinx.serialization.Serializable

enum class AcademicQuestion { NEXT, TODAY, TOMORROW, EVENTS, WEEK, DEADLINES }

enum class AcademicCalendarKind { TIMETABLE, ACADEMIC }

data class AcademicAnswer(val rows: List<AcademicRow>, val total: Int, val fetchedAt: Long)
data class AcademicRow(val title: String, val detail: String, val place: String = "")

data class AcademicIndexedEvent(
    val id: String,
    val kind: AcademicCalendarKind,
    val title: String,
    val startAt: Long,
    val endAt: Long,
    val isAllDay: Boolean,
    val expiresAt: Long = 0L,
    val weekday: Int? = null,
    val place: String = "",
    val keywords: List<String> = emptyList(),
)

data class AcademicIndexSnapshot(
    val owner: String,
    val term: String,
    val events: List<AcademicIndexedEvent>,
    val expiresAt: Long,
)

data class AcademicIndexContext(
    val owner: String,
    val term: String,
    val generation: Long,
    val enabled: Boolean,
    val isDemo: Boolean,
)

@Serializable
internal data class PendingWork(val subject: String, val kind: String, val due: Long)

internal object AcademicQueryPolicy {
    private const val DAY = ReminderTime.DAY
    private val clock = Regex("(?:[01]?[0-9]|2[0-3]):[0-5]?[0-9]")

    fun read(question: AcademicQuestion, display: AcademicWidgetDisplay, now: Long): AcademicAnswer? {
        val weekday = ((ReminderTime.day(now) + 3) % 7).toInt()
        val today = ReminderTime.date(now)
        if (question == AcademicQuestion.EVENTS || question == AcademicQuestion.WEEK) {
            val at = display.calendarFetchedAt
            if (at <= 0 || now - at !in 0..DAY || display.calendarStatus != WidgetSyncStatus.READY) return null
            val week = question == AcademicQuestion.WEEK
            val start = if (week) ReminderTime.date(now - weekday * DAY) else today
            val end = if (week) ReminderTime.date(now + (6 - weekday) * DAY) else today
            if (display.month != start.take(7) || display.month != end.take(7)) return null
            val events = display.events ?: return null
            if (events.any { it.kind.isBlank() }) return null
            val selected = events.filter { it.kind == "학사일정" }
            if (selected.any { ReminderTime.parse(it.start) == null || ReminderTime.parse(it.end) == null ||
                    it.start > it.end || it.title.isBlank() }) return null
            val rows = selected.filter { it.start.take(10) <= end && it.end.take(10) >= start }
                .distinctBy { Triple(it.id, it.start, it.end) }.sortedBy { it.start }
                .map {
                    val from = it.start.substring(5, 10).replace('-', '/')
                    val to = it.end.substring(5, 10).replace('-', '/')
                    AcademicRow(it.title, if (from == to) from else "$from – $to")
                }
            return AcademicAnswer(rows.take(3), rows.size, at)
        }
        if (question == AcademicQuestion.DEADLINES) return null
        val at = display.timetableFetchedAt
        if (at <= 0 || now - at !in 0..DAY) return null
        val day = if (question == AcademicQuestion.TOMORROW) (weekday + 1) % 7 else weekday
        val minute = ((now + ReminderTime.SEOUL_OFFSET) % DAY) / 60000
        val classes = display.classes ?: return null
        if (classes.any { it.day !in 0..6 || it.title.isBlank() || !clock.matches(it.startTime) ||
                !clock.matches(it.endTime) || minutes(it.startTime) >= minutes(it.endTime) }) return null
        val next = question == AcademicQuestion.NEXT
        val ordered = classes.distinct().filter { it.day == day && (!next || minutes(it.startTime) > minute) }
            .sortedBy { minutes(it.startTime) }
        val selected = if (next) ordered.takeWhile { minutes(it.startTime) == minutes(ordered.first().startTime) } else ordered
        return AcademicAnswer(selected.take(3).map {
            AcademicRow(it.title, "${formatted(it.startTime)} – ${formatted(it.endTime)}", it.info.substringBefore('/', ""))
        }, selected.size, at)
    }

    private fun formatted(value: String) = value.split(':').joinToString(":") { it.padStart(2, '0') }
    private fun minutes(value: String) = AcademicWidgetPolicy.minutes(value)

    fun deadlines(items: List<PendingWork>, at: Long, now: Long): AcademicAnswer? {
        if (at <= 0 || now - at !in 0..1_800_000L) return null
        val pending = items.filter { it.due > now }.sortedBy { it.due }
        val rows = pending.take(3).map {
            val kind = when (it.kind) {
                "onlineLecture" -> "온라인 강의"
                "task" -> "과제"
                "teamTask" -> "팀 과제"
                else -> return null
            }
            if (it.subject.isBlank() || it.due > 7_258_118_400_000L) return null
            val minutes = (it.due + ReminderTime.SEOUL_OFFSET) % DAY / 60000
            val time = "${minutes / 60}시 ${minutes % 60}분"
            val date = ReminderTime.date(it.due)
            AcademicRow("${it.subject} $kind", "${date.substring(5, 7)}월 ${date.substring(8)}일 $time 마감")
        }
        return AcademicAnswer(rows, pending.size, at)
    }

    fun indexSnapshot(display: AcademicWidgetDisplay, now: Long): AcademicIndexSnapshot {
        val events = indexEvents(display, now)
        val expiresAt = events.minOfOrNull { it.expiresAt } ?: 0L
        return AcademicIndexSnapshot(
            owner = display.owner,
            term = display.term,
            events = events,
            expiresAt = expiresAt,
        )
    }

    fun indexEvents(display: AcademicWidgetDisplay, now: Long): List<AcademicIndexedEvent> {
        val result = mutableListOf<AcademicIndexedEvent>()
        val weekday = ((ReminderTime.day(now) + 3) % 7).toInt()
        val mondayDate = ReminderTime.date(now - weekday * DAY)
        val mondayStart = ReminderTime.parse("$mondayDate 00:00")

        val timetableAt = display.timetableFetchedAt
        val classes = display.classes
        if (mondayStart != null && timetableAt > 0 && now - timetableAt in 0..DAY && classes != null &&
            classes.none {
                it.day !in 0..6 || it.title.isBlank() || !clock.matches(it.startTime) ||
                    !clock.matches(it.endTime) || minutes(it.startTime) >= minutes(it.endTime)
            }
        ) {
            val timetableExpiresAt = timetableAt + DAY
            classes.distinct()
                .sortedWith(compareBy({ it.day }, { minutes(it.startTime) }, { it.title }))
                .forEach { item ->
                    val title = cleanText(item.title)
                    if (title.isBlank()) return@forEach
                    val place = cleanText(item.info.substringBefore('/', ""))
                    val startMs = mondayStart + item.day * DAY + minutes(item.startTime) * 60_000L
                    val endMs = mondayStart + item.day * DAY + minutes(item.endTime) * 60_000L
                    val startLabel = formatted(item.startTime)
                    val endLabel = formatted(item.endTime)
                    result += AcademicIndexedEvent(
                        id = opaqueId("cls", "${display.owner}|${display.term}|${item.day}|$startLabel-$endLabel|$title|$place"),
                        kind = AcademicCalendarKind.TIMETABLE,
                        title = title,
                        startAt = startMs,
                        endAt = endMs,
                        isAllDay = false,
                        expiresAt = timetableExpiresAt,
                        weekday = item.day,
                        place = place,
                        keywords = listOf("수업", "시간표", "강의", "class", "lecture", "timetable"),
                    )
                }
        }

        val calendarAt = display.calendarFetchedAt
        val events = display.events
        if (calendarAt > 0 && now - calendarAt in 0..DAY && display.calendarStatus == WidgetSyncStatus.READY &&
            events != null && events.none { it.kind.isBlank() }
        ) {
            val calendarExpiresAt = calendarAt + DAY
            val school = events.filter { it.kind == "학사일정" }
            val valid = school.all {
                ReminderTime.parse(it.start) != null && ReminderTime.parse(it.end) != null &&
                    it.start <= it.end && it.title.isNotBlank()
            }
            if (valid) {
                school.distinctBy { Triple(it.id, it.start, it.end) }
                    .sortedBy { it.start }
                    .forEach { event ->
                        val title = cleanText(event.title)
                        if (title.isBlank()) return@forEach
                        val isAllDay = event.start.trim().length <= 10 && event.end.trim().length <= 10
                        val startMs = if (isAllDay) {
                            ReminderTime.parse("${event.start.take(10)} 00:00")
                        } else {
                            ReminderTime.parse(event.start)
                        } ?: return@forEach
                        val endMs = if (isAllDay) {
                            ReminderTime.parse("${event.end.take(10)} 00:00")?.plus(DAY)
                        } else {
                            ReminderTime.parse(event.end)?.coerceAtLeast(startMs + 60_000L)
                        } ?: return@forEach
                        result += AcademicIndexedEvent(
                            id = opaqueId("acd", "${display.owner}|${event.id}|${event.start}|${event.end}"),
                            kind = AcademicCalendarKind.ACADEMIC,
                            title = title,
                            startAt = startMs,
                            endAt = endMs,
                            isAllDay = isAllDay,
                            expiresAt = calendarExpiresAt,
                            weekday = null,
                            place = "",
                            keywords = academicKeywords(title),
                        )
                    }
            }
        }

        return result
    }

    private fun opaqueId(prefix: String, seed: String): String =
        "${prefix}_${sha256Hex(seed).take(32)}"

    private fun sha256Hex(input: String): String {
        val bytes = input.encodeToByteArray()
        val bitLen = bytes.size.toLong() * 8L
        val paddedSize = ((bytes.size + 9 + 63) / 64) * 64
        val padded = ByteArray(paddedSize)
        bytes.copyInto(padded)
        padded[bytes.size] = 0x80.toByte()
        for (i in 0..7) {
            padded[paddedSize - 1 - i] = ((bitLen ushr (i * 8)) and 0xffL).toByte()
        }
        val h = intArrayOf(
            0x6a09e667, 0xbb67ae85.toInt(), 0x3c6ef372, 0xa54ff53a.toInt(),
            0x510e527f, 0x9b05688c.toInt(), 0x1f83d9ab, 0x5be0cd19,
        )
        val k = intArrayOf(
            0x428a2f98, 0x71374491, 0xb5c0fbcf.toInt(), 0xe9b5dba5.toInt(), 0x3956c25b, 0x59f111f1, 0x923f82a4.toInt(), 0xab1c5ed5.toInt(),
            0xd807aa98.toInt(), 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe.toInt(), 0x9bdc06a7.toInt(), 0xc19bf174.toInt(),
            0xe49b69c1.toInt(), 0xefbe4786.toInt(), 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
            0x983e5152.toInt(), 0xa831c66d.toInt(), 0xb00327c8.toInt(), 0xbf597fc7.toInt(), 0xc6e00bf3.toInt(), 0xd5a79147.toInt(), 0x06ca6351, 0x14292967,
            0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e.toInt(), 0x92722c85.toInt(),
            0xa2bfe8a1.toInt(), 0xa81a664b.toInt(), 0xc24b8b70.toInt(), 0xc76c51a3.toInt(), 0xd192e819.toInt(), 0xd6990624.toInt(), 0xf40e3585.toInt(), 0x106aa070,
            0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
            0x748f82ee, 0x78a5636f, 0x84c87814.toInt(), 0x8cc70208.toInt(), 0x90befffa.toInt(), 0xa4506ceb.toInt(), 0xbef9a3f7.toInt(), 0xc67178f2.toInt(),
        )
        val w = IntArray(64)
        var offset = 0
        while (offset < paddedSize) {
            for (i in 0..15) {
                val base = offset + i * 4
                w[i] = ((padded[base].toInt() and 0xff) shl 24) or
                    ((padded[base + 1].toInt() and 0xff) shl 16) or
                    ((padded[base + 2].toInt() and 0xff) shl 8) or
                    (padded[base + 3].toInt() and 0xff)
            }
            for (i in 16..63) {
                val s0 = w[i - 15].rotateRight(7) xor w[i - 15].rotateRight(18) xor (w[i - 15] ushr 3)
                val s1 = w[i - 2].rotateRight(17) xor w[i - 2].rotateRight(19) xor (w[i - 2] ushr 10)
                w[i] = w[i - 16] + s0 + w[i - 7] + s1
            }
            var a = h[0]; var b = h[1]; var c = h[2]; var d = h[3]
            var e = h[4]; var f = h[5]; var g = h[6]; var hh = h[7]
            for (i in 0..63) {
                val s1 = e.rotateRight(6) xor e.rotateRight(11) xor e.rotateRight(25)
                val ch = (e and f) xor (e.inv() and g)
                val temp1 = hh + s1 + ch + k[i] + w[i]
                val s0 = a.rotateRight(2) xor a.rotateRight(13) xor a.rotateRight(22)
                val maj = (a and b) xor (a and c) xor (b and c)
                val temp2 = s0 + maj
                hh = g; g = f; f = e; e = d + temp1
                d = c; c = b; b = a; a = temp1 + temp2
            }
            h[0] += a; h[1] += b; h[2] += c; h[3] += d
            h[4] += e; h[5] += f; h[6] += g; h[7] += hh
            offset += 64
        }
        val chars = "0123456789abcdef"
        return buildString(64) {
            for (word in h) {
                for (shift in 28 downTo 0 step 4) {
                    append(chars[(word ushr shift) and 0xf])
                }
            }
        }
    }

    private fun cleanText(value: String): String =
        value.map { if (it.isISOControl()) ' ' else it }.joinToString("").trim().take(80)

    private fun academicKeywords(title: String): List<String> {
        val tags = linkedSetOf("학사일정", "학교 일정", "광운대 학사일정", "academic calendar")
        if ("중간" in title) tags += listOf("중간고사", "시험", "midterm")
        if ("기말" in title) tags += listOf("기말고사", "시험", "final")
        if ("수강" in title) tags += listOf("수강신청", "수강정정", "course registration")
        if ("철회" in title || "취소" in title || "포기" in title) tags += listOf("드랍", "드랍 데드라인", "수강포기", "수강취소", "drop")
        if ("종강" in title) tags += listOf("종강", "학기 종료", "semester end")
        if ("개강" in title) tags += listOf("개강", "학기 시작", "semester start")
        if ("방학" in title) tags += listOf("방학", "vacation")
        if ("휴강" in title || "공휴일" in title || "기념일" in title || "휴일" in title) tags += listOf("휴강", "휴일", "holiday")
        return tags.toList()
    }
}
