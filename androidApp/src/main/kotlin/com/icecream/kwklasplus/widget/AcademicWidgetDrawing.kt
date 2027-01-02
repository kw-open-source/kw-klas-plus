package com.icecream.kwklasplus.widget

import android.graphics.*
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import com.icecream.kwklasplus.core.academic.*
import java.time.LocalDate
import java.time.YearMonth

internal object AcademicWidgetDrawing {
    fun draw(
        kind: AcademicWidgetKind,
        snapshot: AcademicWidgetSnapshot,
        width: Int,
        height: Int,
        dark: Boolean,
        resolution: WidgetBitmapResolution = WidgetBitmapResolution(width, height),
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(resolution.width, resolution.height, Bitmap.Config.ARGB_8888)
        bitmap.density = Bitmap.DENSITY_NONE
        val canvas = Canvas(bitmap)
        canvas.scale(resolution.width.toFloat() / width, resolution.height.toFloat() / height)
        val pen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
        if (kind == AcademicWidgetKind.CALENDAR) {
            calendar(canvas, pen, snapshot.calendar.orEmpty(), width.toFloat(), height.toFloat(), dark)
        } else {
            val entries = snapshot.timetable.orEmpty()
            val colors = TimetableColorPolicy.assign(entries.map(TimetableEntry::title))
            timetable(canvas, pen, AcademicWidgetPolicy.weekdays(entries), colors, width.toFloat(), height.toFloat(), dark)
        }
        return bitmap
    }

    private fun colorOf(pair: WidgetColorPair, dark: Boolean): Int =
        Color.parseColor(if (dark) pair.dark else pair.light)

    private fun drawEllipsizedText(
        canvas: Canvas,
        pen: Paint,
        value: String,
        x: Float,
        baseline: Float,
        maxWidth: Float,
        size: Float,
        color: Int,
        bold: Boolean = false,
        align: Paint.Align = Paint.Align.LEFT,
    ) {
        if (maxWidth <= 0f || value.isEmpty()) return
        pen.color = color
        pen.textSize = size
        pen.style = Paint.Style.FILL
        pen.textAlign = align
        pen.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        var label = value
        if (pen.measureText(label) > maxWidth) {
            val ellipsisWidth = pen.measureText("…")
            val count = pen.breakText(label, true, (maxWidth - ellipsisWidth).coerceAtLeast(0f), null)
            label = label.take(count) + "…"
        }
        canvas.drawText(label, x, baseline, pen)
        pen.textAlign = Paint.Align.LEFT
    }

    private fun calendar(
        canvas: Canvas,
        pen: Paint,
        events: List<CalendarEvent>,
        width: Float,
        height: Float,
        dark: Boolean,
    ) {
        val today = LocalDate.now()
        val month = YearMonth.from(today)
        val previousMonth = month.minusMonths(1)
        val daysInMonth = month.lengthOfMonth()
        val prevDays = previousMonth.lengthOfMonth()
        val offset = month.atDay(1).dayOfWeek.value % 7
        val weeks = (offset + daysInMonth + 6) / 7

        val ink = colorOf(WidgetDesignSystem.Surfaces.textPrimary, dark)
        val secondary = colorOf(WidgetDesignSystem.Surfaces.textSecondary, dark)
        val muted = colorOf(WidgetDesignSystem.Surfaces.textMuted, dark)
        val divider = colorOf(WidgetDesignSystem.Surfaces.divider, dark)
        val sundayColor = colorOf(WidgetDesignSystem.Surfaces.sunday, dark)
        val saturdayColor = colorOf(WidgetDesignSystem.Surfaces.saturday, dark)
        val brandPrimary = colorOf(WidgetDesignSystem.Surfaces.brandPrimary, dark)
        val brandOnPrimary = colorOf(WidgetDesignSystem.Surfaces.brandOnPrimary, dark)

        val headerHeight = 20f
        val cellW = width / 7f
        val cellH = (height - headerHeight) / weeks.toFloat()

        // 요일 헤더 (이미지 1 · iOS 11pt semibold 중앙 정렬)
        listOf("일", "월", "화", "수", "목", "금", "토").forEachIndexed { col, label ->
            val colColor = when (col) {
                0 -> sundayColor
                6 -> saturdayColor
                else -> secondary
            }
            drawEllipsizedText(
                canvas, pen, label,
                x = col * cellW + cellW / 2f,
                baseline = 13.5f,
                maxWidth = cellW - 4f,
                size = 11f,
                color = colColor,
                bold = true,
                align = Paint.Align.CENTER,
            )
        }

        // 주간 수평 헤어라인 구분선만 표시 (iOS 0.6pt)
        pen.style = Paint.Style.STROKE
        pen.strokeWidth = 0.7f
        pen.color = divider
        for (week in 0 until weeks) {
            val y = headerHeight + week * cellH
            canvas.drawLine(0f, y, width, y, pen)
        }
        pen.style = Paint.Style.FILL

        // 날짜 숫자 렌더링 (iOS 11pt · 19pt 원형 오늘 배지 · 수직 중앙 정렬)
        val totalSlots = weeks * 7
        for (slot in 0 until totalSlots) {
            val col = slot % 7
            val week = slot / 7
            val centerX = col * cellW + cellW / 2f
            val rowTop = headerHeight + week * cellH
            val dayCenterY = rowTop + 11.5f
            val dayOffset = slot - offset
            val isCurrentMonth = dayOffset in 0 until daysInMonth
            val displayDay = when {
                dayOffset < 0 -> prevDays + dayOffset + 1
                dayOffset >= daysInMonth -> dayOffset - daysInMonth + 1
                else -> dayOffset + 1
            }
            val isToday = isCurrentMonth && displayDay == today.dayOfMonth

            if (isToday) {
                pen.color = brandPrimary
                canvas.drawCircle(centerX, dayCenterY, 9.2f, pen)
            }

            val dayColor = when {
                isToday -> brandOnPrimary
                !isCurrentMonth -> muted
                col == 0 -> sundayColor
                col == 6 -> saturdayColor
                else -> ink
            }
            pen.textSize = 11f
            pen.typeface = if (isToday || isCurrentMonth) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            val dayFm = pen.fontMetrics
            val dayBaseline = dayCenterY - (dayFm.ascent + dayFm.descent) / 2f
            drawEllipsizedText(
                canvas, pen, displayDay.toString(),
                x = centerX,
                baseline = dayBaseline,
                maxWidth = cellW - 4f,
                size = 11f,
                color = dayColor,
                bold = isToday || isCurrentMonth,
                align = Paint.Align.CENTER,
            )
        }

        // 이벤트 바 (iOS: barTopOffset=22, barH=13.5, barGap=2, textSize=9.5, accentWidth=2.5)
        val barTopOffset = 22f
        val barGap = 2f
        val barHeight = 13.5f
        val barStep = barHeight + barGap
        val lanes = ((cellH - barTopOffset - 1f) / barStep).toInt().coerceAtLeast(0)
        val bars = AcademicWidgetPolicy.monthBars(events, month.toString(), daysInMonth, offset)
        val overflow = mutableMapOf<Pair<Int, Int>, Int>()

        bars.forEach { bar ->
            if (bar.lane >= lanes) {
                for (column in bar.column until bar.column + bar.span) {
                    val key = bar.week to column
                    overflow[key] = (overflow[key] ?: 0) + 1
                }
            } else {
                val left = bar.column * cellW + if (bar.startsInBar) 1.5f else 0f
                val right = (bar.column + bar.span) * cellW - if (bar.endsInBar) 1.5f else 0f
                val top = headerHeight + bar.week * cellH + barTopOffset + bar.lane * barStep
                val bottom = minOf(top + barHeight, headerHeight + (bar.week + 1) * cellH - 1.5f)
                if (bottom > top + 2f && right > left + 2f) {
                    val themedTone = WidgetDesignSystem.resolveEventTone(bar.event.color, bar.event.id, bar.event.kind)
                    val tone = if (dark) themedTone.dark else themedTone.light
                    val tintColor = Color.parseColor(tone.tint)
                    val accentColor = Color.parseColor(tone.accent)
                    val textColor = Color.parseColor(tone.text)

                    val leftRadius = if (bar.startsInBar) 3.5f else 0f
                    val rightRadius = if (bar.endsInBar) 3.5f else 0f
                    val radii = floatArrayOf(
                        leftRadius, leftRadius,
                        rightRadius, rightRadius,
                        rightRadius, rightRadius,
                        leftRadius, leftRadius,
                    )
                    val pillPath = Path().apply {
                        addRoundRect(RectF(left, top, right, bottom), radii, Path.Direction.CW)
                    }
                    pen.color = tintColor
                    canvas.drawPath(pillPath, pen)

                    if (bar.startsInBar) {
                        val accentWidth = 2.5f
                        pen.color = accentColor
                        canvas.drawRoundRect(
                            RectF(left, top + 0.5f, left + accentWidth, bottom - 0.5f),
                            accentWidth / 2f,
                            accentWidth / 2f,
                            pen,
                        )
                    }

                    if (bottom - top >= 10.5f) {
                        val textLeft = left + if (bar.startsInBar) 5.8f else 4f
                        pen.textSize = 9.5f
                        pen.typeface = Typeface.DEFAULT_BOLD
                        val fm = pen.fontMetrics
                        val textBaseline = (top + bottom) / 2f - (fm.ascent + fm.descent) / 2f
                        drawEllipsizedText(
                            canvas, pen, bar.event.title,
                            x = textLeft,
                            baseline = textBaseline,
                            maxWidth = (right - textLeft - 2.5f).coerceAtLeast(0f),
                            size = 9.5f,
                            color = textColor,
                            bold = true,
                        )
                    }
                }
            }
        }

        overflow.forEach { (key, count) ->
            val x = (key.second + 1) * cellW - 2f
            val y = headerHeight + key.first * cellH + 14.5f
            drawEllipsizedText(
                canvas, pen, "+$count",
                x = x,
                baseline = y,
                maxWidth = cellW * 0.45f,
                size = 8.5f,
                color = secondary,
                bold = true,
                align = Paint.Align.RIGHT,
            )
        }
    }

    private fun timetable(
        canvas: Canvas,
        pen: Paint,
        entries: List<TimetableEntry>,
        colors: Map<String, TimetableColor>,
        width: Float,
        height: Float,
        dark: Boolean,
    ) {
        val ink = colorOf(WidgetDesignSystem.Surfaces.textPrimary, dark)
        val secondary = colorOf(WidgetDesignSystem.Surfaces.textSecondary, dark)
        val divider = colorOf(WidgetDesignSystem.Surfaces.divider, dark)
        val brandPrimary = colorOf(WidgetDesignSystem.Surfaces.brandPrimary, dark)
        val todayTint = colorOf(WidgetDesignSystem.Surfaces.todayColumnTint, dark)

        if (entries.isEmpty()) {
            drawEllipsizedText(
                canvas, pen, "평일 수업이 없어요.",
                x = width / 2f,
                baseline = height / 2f,
                maxWidth = width - 16f,
                size = 12f,
                color = secondary,
                align = Paint.Align.CENTER,
            )
            return
        }

        val days = 5
        val todayWeekday = LocalDate.now().dayOfWeek.value - 1
        val firstHour = entries.minOf { AcademicWidgetPolicy.minutes(it.startTime) / 60 }.coerceIn(0, 23)
        val lastHour = entries.maxOf { (AcademicWidgetPolicy.minutes(it.endTime) + 59) / 60 }.coerceIn(firstHour + 1, 24)
        val left = 20f
        val top = 19f
        val cellW = (width - left) / days
        val minuteH = (height - top) / ((lastHour - firstHour) * 60f)

        // 오늘 요일 컬럼에 은은한 하이라이트 배경
        if (todayWeekday in 0 until days) {
            val colLeft = left + todayWeekday * cellW
            pen.color = todayTint
            canvas.drawRoundRect(
                RectF(colLeft + 1f, top, colLeft + cellW - 1f, height),
                6f, 6f, pen,
            )
        }

        // 요일 헤더 (iOS 11pt 중앙 정렬, 오늘 요일 버건디 강조)
        listOf("월", "화", "수", "목", "금").forEachIndexed { index, label ->
            val isToday = index == todayWeekday
            drawEllipsizedText(
                canvas, pen, label,
                x = left + index * cellW + cellW / 2f,
                baseline = 12.5f,
                maxWidth = cellW - 4f,
                size = 11f,
                color = if (isToday) brandPrimary else secondary,
                bold = isToday,
                align = Paint.Align.CENTER,
            )
        }

        // 수평 시간 구분선 (iOS 0.5pt · 9pt 시간 숫자)
        pen.style = Paint.Style.STROKE
        pen.strokeWidth = 0.6f
        pen.color = divider
        for (hour in firstHour..lastHour) {
            val y = top + (hour - firstHour) * 60f * minuteH
            canvas.drawLine(left, y, width, y, pen)
            if (y < height - 10f) {
                pen.style = Paint.Style.FILL
                drawEllipsizedText(
                    canvas, pen, "$hour",
                    x = left - 4f,
                    baseline = y + 3.5f,
                    maxWidth = left - 4f,
                    size = 9f,
                    color = secondary,
                    align = Paint.Align.RIGHT,
                )
                pen.style = Paint.Style.STROKE
                pen.color = divider
            }
        }
        pen.style = Paint.Style.FILL

        // 수업 카드 렌더링 (iOS: cornerRadius 6, 2.2pt 좌측 바, 9.8pt 볼드 제목, 8.5pt 강의실)
        entries.filter { it.day in 0 until days }.forEach { entry ->
            val x = left + entry.day * cellW + 1.5f
            val y = top + (AcademicWidgetPolicy.minutes(entry.startTime) - firstHour * 60) * minuteH + 1f
            val end = top + (AcademicWidgetPolicy.minutes(entry.endTime) - firstHour * 60) * minuteH - 1f
            val bottom = end.coerceAtLeast(y + 14f)
            val cardRight = x + cellW - 3f
            val subjectColor = TimetableColorPolicy.assignedColor(entry.title, colors)
            val fill = WidgetColors.fill(subjectColor, dark)
            val textInk = WidgetColors.text(subjectColor, dark)

            pen.color = fill
            canvas.drawRoundRect(RectF(x, y, cardRight, bottom), 6f, 6f, pen)

            val accentAlphaColor = Color.argb(
                if (dark) 165 else 140,
                Color.red(textInk),
                Color.green(textInk),
                Color.blue(textInk),
            )
            pen.color = accentAlphaColor
            canvas.drawRoundRect(RectF(x + 3.2f, y + 3f, x + 5.4f, (bottom - 3f).coerceAtLeast(y + 5f)), 1.1f, 1.1f, pen)

            val save = canvas.save()
            canvas.clipRect(x, y, cardRight, bottom)
            val contentLeft = x + 8.5f
            val contentWidth = (cardRight - contentLeft - 3f).toInt().coerceAtLeast(1)
            val availableHeight = (bottom - y - 6f).coerceAtLeast(0f)
            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                textSize = 9.8f
                color = textInk
                typeface = Typeface.DEFAULT_BOLD
            }
            val titleLayout = StaticLayout.Builder.obtain(entry.title, 0, entry.title.length, titlePaint, contentWidth)
                .setIncludePad(false)
                .setLineSpacing(0f, 1.05f)
                .setMaxLines(if (availableHeight >= 28f) 2 else 1)
                .setEllipsize(TextUtils.TruncateAt.END)
                .build()
            canvas.translate(contentLeft, y + 3.5f)
            titleLayout.draw(canvas)
            val room = entry.info.substringBefore('/').trim()
            if (room.isNotEmpty() && availableHeight - titleLayout.height >= 10f) {
                val roomColor = Color.argb(200, Color.red(textInk), Color.green(textInk), Color.blue(textInk))
                drawEllipsizedText(
                    canvas, pen, room,
                    x = 0f,
                    baseline = titleLayout.height + 9.5f,
                    maxWidth = contentWidth.toFloat(),
                    size = 8.5f,
                    color = roomColor,
                )
            }
            canvas.restoreToCount(save)
        }
    }
}
