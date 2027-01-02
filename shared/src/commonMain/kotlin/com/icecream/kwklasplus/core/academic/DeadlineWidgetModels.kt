package com.icecream.kwklasplus.core.academic

import com.icecream.kwklasplus.core.notification.ReminderTime
import kotlinx.serialization.Serializable

@Serializable
data class AcademicWidgetDeadline(
    val id: String,
    val subjectId: String,
    val subjectName: String,
    val title: String,
    val kind: String,
    val startEpochMillis: Long? = null,
    val dueEpochMillis: Long,
)

data class DeadlineWidgetPresentation(
    val item: AcademicWidgetDeadline,
    val kindLabel: String,
    val urgency: DeadlineUrgency,
    val remainingMillis: Long,
    val isUnder24Hours: Boolean,
    val daysRemaining: Int,
    val countdownText: String,
    val dueShortText: String,
)

object DeadlineWidgetPolicy {
    private const val HOUR_MILLIS = 3_600_000L
    private const val DAY_MILLIS = 86_400_000L

    fun upcoming(items: List<AcademicWidgetDeadline>, nowEpochMillis: Long): List<AcademicWidgetDeadline> =
        items.filter { it.dueEpochMillis > nowEpochMillis }
            .sortedWith(compareBy({ it.dueEpochMillis }, { it.subjectName }, { it.title }, { it.id }))

    fun mostUrgent(items: List<AcademicWidgetDeadline>, nowEpochMillis: Long): AcademicWidgetDeadline? =
        upcoming(items, nowEpochMillis).firstOrNull()

    fun kindLabel(kind: String): String = when (kind) {
        "onlineLecture" -> "온라인 강의"
        "task" -> "과제"
        "teamTask" -> "팀플"
        else -> "할 일"
    }

    fun kindShortLabel(kind: String): String = when (kind) {
        "onlineLecture" -> "강의"
        "task" -> "과제"
        "teamTask" -> "팀플"
        else -> "할 일"
    }

    fun present(item: AcademicWidgetDeadline, nowEpochMillis: Long): DeadlineWidgetPresentation {
        val remainingMillis = (item.dueEpochMillis - nowEpochMillis).coerceAtLeast(0L)
        val under24h = remainingMillis < DAY_MILLIS
        val todayDay = ReminderTime.day(nowEpochMillis)
        val dueDay = ReminderTime.day(item.dueEpochMillis)
        val daysRemaining = (dueDay - todayDay).toInt().coerceAtLeast(0)
        val urgency = when {
            under24h -> DeadlineUrgency.CRITICAL
            daysRemaining <= 1 -> DeadlineUrgency.URGENT
            daysRemaining <= 3 -> DeadlineUrgency.SOON
            else -> DeadlineUrgency.RELAXED
        }
        val countdownText = if (under24h) {
            formatHms(remainingMillis)
        } else {
            "D-$daysRemaining"
        }
        return DeadlineWidgetPresentation(
            item = item,
            kindLabel = kindLabel(item.kind),
            urgency = urgency,
            remainingMillis = remainingMillis,
            isUnder24Hours = under24h,
            daysRemaining = daysRemaining,
            countdownText = countdownText,
            dueShortText = formatDueShort(item.dueEpochMillis),
        )
    }

    fun formatHms(remainingMillis: Long): String {
        val totalSeconds = (remainingMillis / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return "${hours.toString().padStart(2, '0')}:${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
    }

    fun formatDueShort(epochMillis: Long): String {
        val date = ReminderTime.date(epochMillis)
        val month = date.substring(5, 7).toIntOrNull() ?: 1
        val day = date.substring(8, 10).toIntOrNull() ?: 1
        val kstMillis = ((epochMillis + ReminderTime.SEOUL_OFFSET) % DAY_MILLIS + DAY_MILLIS) % DAY_MILLIS
        val hour = (kstMillis / HOUR_MILLIS).toInt()
        val minute = ((kstMillis % HOUR_MILLIS) / 60_000L).toInt()
        return "$month/$day ${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"
    }
}
