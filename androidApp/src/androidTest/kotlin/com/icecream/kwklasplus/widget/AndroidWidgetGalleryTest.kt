package com.icecream.kwklasplus.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.*
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ListView
import android.widget.RemoteViews
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.icecream.kwklasplus.R
import com.icecream.kwklasplus.core.academic.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

@RunWith(AndroidJUnit4::class)
class AndroidWidgetGalleryTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val baseContext = instrumentation.targetContext

    private fun themed(dark: Boolean): Context = baseContext.createConfigurationContext(
        Configuration(baseContext.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        },
    )

    private fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()

    private fun renderRemoteViews(
        ctx: Context,
        rv: RemoteViews,
        widthDp: Int,
        heightDp: Int,
        populateList: ((View) -> Unit)? = null,
    ): Bitmap {
        val parent = FrameLayout(ctx)
        val view = rv.apply(ctx, parent)
        populateList?.invoke(view)
        val w = dp(ctx, widthDp)
        val h = dp(ctx, heightDp)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, w, h)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        return bmp
    }

    private fun save(name: String, bmp: Bitmap) {
        val dir = File(baseContext.getExternalFilesDir(null), "android_widget_gallery").apply { mkdirs() }
        File(dir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private data class Tile(val bitmap: Bitmap, val x: Int, val y: Int, val label: String? = null)

    private fun composeBoard(
        name: String,
        title: String,
        dark: Boolean,
        width: Int,
        height: Int,
        tiles: List<Tile>,
    ) {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.parseColor(if (dark) "#1C1A1D" else "#F3EEF0"))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
        val d = baseContext.resources.displayMetrics.density

        paint.color = Color.parseColor(if (dark) "#F5EFF1" else "#2B2125")
        paint.textSize = 18f * d
        paint.typeface = Typeface.DEFAULT_BOLD
        canvas.drawText(title, 28f * d, 40f * d, paint)

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor(if (dark) "#000000" else "#FFFFFF")
            setShadowLayer(12f * d, 0f, 5f * d, Color.argb(if (dark) 110 else 32, 0, 0, 0))
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = Color.parseColor(if (dark) "#AEA6AA" else "#6B6366")
            textSize = 11.5f * d
            typeface = Typeface.DEFAULT_BOLD
        }
        for (tile in tiles) {
            tile.label?.let {
                canvas.drawText(it, tile.x.toFloat(), tile.y.toFloat() - 8f * d, labelPaint)
            }
            val rect = RectF(tile.x.toFloat(), tile.y.toFloat(), (tile.x + tile.bitmap.width).toFloat(), (tile.y + tile.bitmap.height).toFloat())
            val r = 20f * d
            canvas.drawRoundRect(rect, r, r, shadowPaint)
            val saveCount = canvas.save()
            val clipPath = Path().apply { addRoundRect(rect, r, r, Path.Direction.CW) }
            canvas.clipPath(clipPath)
            canvas.drawBitmap(tile.bitmap, tile.x.toFloat(), tile.y.toFloat(), null)
            canvas.restoreToCount(saveCount)
        }
        save(name, bmp)
    }

    @Test
    fun allNewAndExistingAndroidProvidersAreRegistered() {
        val installed = AppWidgetManager.getInstance(baseContext).installedProviders
            .filter { it.provider.packageName == baseContext.packageName }
            .map { it.provider.className }
            .toSet()
        for (cls in listOf(
            TimetableWidget::class.java.name,
            TimetableExpandedWidget::class.java.name,
            CalendarWidget::class.java.name,
            CalendarExpandedWidget::class.java.name,
            DdayWidget::class.java.name,
            DeadlineWidget::class.java.name,
            DeadlineExpandedWidget::class.java.name,
        )) {
            assertTrue("Missing widget provider $cls", cls in installed)
        }
    }

    @Test
    fun renderAllAndroidWidgetScreenshots() {
        val today = LocalDate.now()
        val month = YearMonth.from(today)
        val d1 = month.atDay(minOf(2, month.lengthOfMonth())).toString()
        val d6 = month.atDay(minOf(6, month.lengthOfMonth())).toString()
        val d8 = month.atDay(minOf(8, month.lengthOfMonth())).toString()
        val d9 = month.atDay(minOf(9, month.lengthOfMonth())).toString()
        val d15 = month.atDay(minOf(15, month.lengthOfMonth())).toString()
        val d17 = month.atDay(minOf(17, month.lengthOfMonth())).toString()
        val d20 = month.atDay(minOf(20, month.lengthOfMonth())).toString()
        val d23 = month.atDay(minOf(23, month.lengthOfMonth())).toString()
        val dLast = month.atEndOfMonth().toString()

        val events = listOf(
            CalendarEvent("e1", "1학기 강의평가 / 장학금 신청기간", "${d1}T00:00", "${d15}T23:59", "학사일정", "#8B3A4E", ""),
            CalendarEvent("e2", "스터디", "${d6}T16:40", "${d6}T17:10", "개인일정", "#D9822B", ""),
            CalendarEvent("e3", "[과제] 알고리즘 보고서", "${d8}T00:00", "${d8}T23:59", "과제", "#2E6BE6", ""),
            CalendarEvent("e4", "1학기 기말고사", "${d9}T00:00", "${d15}T23:59", "학사일정", "#8B3A4E", ""),
            CalendarEvent("e5", "팀플 회의", "${d17}T14:00", "${d17}T15:30", "개인일정", "#635BFF", ""),
            CalendarEvent("e6", "동아리 정기모임", "${d20}T18:00", "${d20}T20:00", "개인일정", "#148A64", ""),
            CalendarEvent("e7", "하계 계절수업", "${d23}T00:00", "${dLast}T23:59", "학사일정", "#8B3A4E", ""),
        )
        val entries = listOf(
            TimetableEntry("자료구조", 0, "12:00", "13:00", "새빛202", "A"),
            TimetableEntry("운영체제", 0, "13:00", "15:00", "새빛101", "B"),
            TimetableEntry("컴퓨터네트워크", 0, "16:00", "18:00", "비마201", "C"),
            TimetableEntry("인공지능개론", 1, "09:00", "10:30", "참빛302", "D"),
            TimetableEntry("대학영어", 1, "12:00", "13:00", "새빛301", "E"),
            TimetableEntry("웹프로그래밍", 1, "15:00", "16:00", "새빛204", "F"),
            TimetableEntry("선형대수", 2, "12:00", "13:00", "한울102", "G"),
            TimetableEntry("데이터베이스", 2, "15:00", "16:00", "새빛203", "H"),
            TimetableEntry("모바일프로그래밍", 3, "12:00", "13:30", "새빛205", "I"),
            TimetableEntry("캡스톤디자인", 3, "13:30", "15:00", "새빛204", "J"),
            TimetableEntry("알고리즘", 3, "16:00", "18:00", "비마301", "K"),
        )
        val colors = TimetableColorPolicy.assign(entries.map(TimetableEntry::title))
        val snapshot = AcademicWidgetSnapshot(
            owner = "gallery",
            term = "2026,2",
            timetable = entries,
            timetableFetchedAt = System.currentTimeMillis(),
            month = month.toString(),
            calendar = events,
            calendarFetchedAt = System.currentTimeMillis(),
        )

        // 기준 시각을 KST 14:47로 고정해 URGENT(D-1)이 확실히 1일 뒤로 계산되도록 구성
        val baseDayStart = today.atStartOfDay(java.time.ZoneId.of("Asia/Seoul")).toInstant().toEpochMilli()
        val now = baseDayStart + 14 * 3_600_000L + 47 * 60_000L
        val hour = 3_600_000L
        val day = 86_400_000L
        val rawDeadlines = listOf(
            AcademicWidgetDeadline("d1", "S1", "벤처중소기업경영사례연구", "퀴즈", "task", now - day, now + 12 * hour + 43 * 60_000L + 29_000L),
            AcademicWidgetDeadline("d2", "S2", "운영체제", "6주차 온라인 강의", "onlineLecture", now - day, now + day + 5 * hour),
            AcademicWidgetDeadline("d3", "S3", "자료구조", "팀 프로젝트 중간발표", "teamTask", now - day, now + 3 * day),
            AcademicWidgetDeadline("d4", "S4", "컴퓨터네트워크", "실습 보고서 제출", "task", now - day, now + 12 * day),
            AcademicWidgetDeadline("d5", "S5", "인공지능개론", "7주차 온라인 강의", "onlineLecture", now - day, now + 15 * day),
        )
        val presentedDeadlines = rawDeadlines.map { DeadlineWidgetPolicy.present(it, now) }

        val calRows = listOf(
            WidgetRow("1학기 강의평가 / 장학금 신청기간", "6.2 – 6.15 · 학사일정", colorKey = "e1", eventColorHex = "#8B3A4E", eventKind = "학사일정"),
            WidgetRow("1학기 기말고사", "6.9 – 6.15 · 학사일정", colorKey = "e4", eventColorHex = "#8B3A4E", eventKind = "학사일정"),
            WidgetRow("스터디", "16:40 – 17:10 · 개인일정", colorKey = "e2", eventColorHex = "#D9822B", eventKind = "개인일정"),
        )
        val ttRows = listOf(
            WidgetRow("대학영어", "13:00까지", "지금", 45, color = TimetableColorPolicy.assignedColor("대학영어", colors)),
            WidgetRow("웹프로그래밍", "15:00", "2시간 40분 남음", -1, color = TimetableColorPolicy.assignedColor("웹프로그래밍", colors)),
            WidgetRow("인공지능개론", "09:00", "종료", -1, color = TimetableColorPolicy.assignedColor("인공지능개론", colors)),
        )

        instrumentation.runOnMainSync {
            val d = baseContext.resources.displayMetrics.density
            fun p(v: Int) = (v * d).toInt()
            val dlExpandedMap = mutableMapOf<String, Bitmap>()
            val ddayMap = mutableMapOf<String, Bitmap>()

            for (dark in listOf(false, true)) {
                val suffix = if (dark) "dark" else "light"
                val modeTitle = if (dark) "Dark Mode" else "Light Mode"
                val ctx = themed(dark)
                WidgetBitmapCache.clear()

                // 1. Calendar
                val calPres = WidgetPresentation(
                    title = "${today.year}년 ${today.monthValue}월",
                    summary = "",
                    status = "6/9 14:47 업데이트",
                    empty = "일정 없음",
                    rows = calRows,
                    snapshot = snapshot,
                    ready = true,
                    agendaDate = today.toString(),
                    todayEmpty = false,
                )
                val calExp = renderRemoteViews(
                    ctx,
                    AcademicWidgets.view(ctx, 100, AcademicWidgetSpec(AcademicWidgetKind.CALENDAR, AcademicWidgetVariant.EXPANDED), 340, 360, calPres),
                    340, 360,
                )
                val calComp = renderRemoteViews(
                    ctx,
                    AcademicWidgets.view(ctx, 101, AcademicWidgetSpec(AcademicWidgetKind.CALENDAR, AcademicWidgetVariant.COMPACT), 340, 170, calPres),
                    340, 170,
                ) { root -> populateCalendarList(ctx, root, calRows, dark) }
                val calSmall = renderRemoteViews(
                    ctx,
                    AcademicWidgets.view(ctx, 105, AcademicWidgetSpec(AcademicWidgetKind.CALENDAR, AcademicWidgetVariant.COMPACT), 162, 170, calPres),
                    162, 170,
                ) { root -> populateCalendarList(ctx, root, calRows.take(2), dark) }
                composeBoard(
                    name = "android_calendar_$suffix.png",
                    title = "Android 캘린더 위젯 · $modeTitle",
                    dark = dark,
                    width = p(756),
                    height = p(450),
                    tiles = listOf(
                        Tile(calComp, p(28), p(62)),
                        Tile(calSmall, p(28), p(252)),
                        Tile(calExp, p(388), p(62)),
                    ),
                )

                // 2. Timetable
                val ttPres = WidgetPresentation(
                    title = "시간표",
                    summary = "",
                    status = "2026년 2학기",
                    empty = "오늘 수업이 없어요",
                    rows = ttRows,
                    snapshot = snapshot,
                    ready = true,
                )
                val ttExp = renderRemoteViews(
                    ctx,
                    AcademicWidgets.view(ctx, 102, AcademicWidgetSpec(AcademicWidgetKind.TIMETABLE, AcademicWidgetVariant.EXPANDED), 340, 360, ttPres),
                    340, 360,
                )
                val ttComp = renderRemoteViews(
                    ctx,
                    AcademicWidgets.view(ctx, 103, AcademicWidgetSpec(AcademicWidgetKind.TIMETABLE, AcademicWidgetVariant.COMPACT), 340, 170, ttPres),
                    340, 170,
                ) { root -> populateTimetableList(ctx, root, ttRows, dark) }
                val ttFocus = renderRemoteViews(
                    ctx,
                    AcademicWidgets.view(ctx, 104, AcademicWidgetSpec(AcademicWidgetKind.TIMETABLE, AcademicWidgetVariant.COMPACT), 162, 170, ttPres),
                    162, 170,
                )
                composeBoard(
                    name = "android_timetable_$suffix.png",
                    title = "Android 시간표 위젯 · $modeTitle",
                    dark = dark,
                    width = p(756),
                    height = p(450),
                    tiles = listOf(
                        Tile(ttComp, p(28), p(62)),
                        Tile(ttFocus, p(28), p(252)),
                        Tile(ttExp, p(388), p(62)),
                    ),
                )

                // 3. D-Day
                val ddayCal = DdayItem("c1", "1학기 기말고사", today.plusDays(12).toString(), DdaySourceKind.CALENDAR_EVENT, "e4", DdayColorPreset.BURGUNDY)
                val ddayCustom = DdayItem("u1", "토익 정기시험", today.plusDays(40).toString(), DdaySourceKind.CUSTOM, null, DdayColorPreset.COBALT)
                val ddayToday = DdayItem("u2", "캡스톤 최종 발표", today.toString(), DdaySourceKind.CUSTOM, null, DdayColorPreset.EMERALD)
                ddayMap["cal_$suffix"] = renderRemoteViews(ctx, DdayWidgets.buildViewsForItem(ctx, 201, ddayCal, null, today.toString()), 165, 165)
                ddayMap["custom_$suffix"] = renderRemoteViews(ctx, DdayWidgets.buildViewsForItem(ctx, 202, ddayCustom, null, today.toString()), 165, 165)
                ddayMap["today_$suffix"] = renderRemoteViews(ctx, DdayWidgets.buildViewsForItem(ctx, 203, ddayToday, null, today.toString()), 165, 165)
                ddayMap["wide_$suffix"] = renderRemoteViews(
                    ctx,
                    DdayWidgets.buildViewsForItem(ctx, 204, if (dark) ddayCustom else ddayCal, null, today.toString(), widthDp = 340),
                    340, 165,
                )

                // 4. Deadline Expanded
                val dlLoaded = DeadlineWidgets.LoadedDeadlines(presentedDeadlines, true, "남은 할 일이 없어요", "업데이트 오후 2시 47분")
                dlExpandedMap[suffix] = renderRemoteViews(ctx, DeadlineWidgets.buildExpandedViews(ctx, 300, dlLoaded), 340, 360) { root ->
                    populateDeadlineList(ctx, root, presentedDeadlines, dark)
                }
            }

            // Compose D-Day combined Light/Dark board
            composeBoard(
                name = "android_dday_showcase.png",
                title = "Android 디데이 위젯 (캘린더 연동 · 직접 추가 · Light / Dark)",
                dark = false,
                width = p(760),
                height = p(434),
                tiles = listOf(
                    Tile(ddayMap.getValue("cal_light"), p(28), p(62)),
                    Tile(ddayMap.getValue("custom_light"), p(211), p(62)),
                    Tile(ddayMap.getValue("wide_light"), p(394), p(62)),
                    Tile(ddayMap.getValue("cal_dark"), p(28), p(245)),
                    Tile(ddayMap.getValue("today_dark"), p(211), p(245)),
                    Tile(ddayMap.getValue("wide_dark"), p(394), p(245)),
                ),
            )

            // Compose Deadline Expanded Light/Dark board
            composeBoard(
                name = "android_deadlines_expanded.png",
                title = "Android 남은 할 일 위젯 (확장형 리스트 · Light / Dark)",
                dark = false,
                width = p(756),
                height = p(450),
                tiles = listOf(
                    Tile(dlExpandedMap.getValue("light"), p(28), p(62)),
                    Tile(dlExpandedMap.getValue("dark"), p(388), p(62)),
                ),
            )

            // Compose Deadline Compact Urgency 4 tiers + Done
            val lightCtx = themed(false)
            val cases = listOf(
                Triple("CRITICAL (<24h)", presentedDeadlines, 0),
                Triple("URGENT (D-1)", presentedDeadlines.drop(1), 1),
                Triple("SOON (D-3)", presentedDeadlines.drop(2), 2),
                Triple("RELAXED (D-12)", presentedDeadlines.drop(3), 3),
                Triple("완료 상태", emptyList(), 4),
            )
            val compactTiles = cases.map { (label, list, idx) ->
                val loaded = DeadlineWidgets.LoadedDeadlines(list, true, "남은 할 일이 없어요", "업데이트 오후 2시 47분")
                val rv = DeadlineWidgets.buildCompactViews(lightCtx, 310 + idx, loaded)
                val bmp = renderRemoteViews(lightCtx, rv, 165, 165) { root ->
                    val first = list.firstOrNull()
                    if (first != null && first.isUnder24Hours) {
                        root.findViewById<View>(R.id.deadline_compact_chronometer)?.visibility = View.GONE
                        root.findViewById<TextView>(R.id.deadline_compact_countdown)?.apply {
                            visibility = View.VISIBLE
                            text = first.countdownText
                        }
                    }
                }
                Tile(bmp, p(28 + idx * 181), p(82), label)
            }
            composeBoard(
                name = "android_deadlines_compact.png",
                title = "Android 남은 할 일 위젯 (축소형 · 긴급도 4단계 + 완료)",
                dark = false,
                width = p(946),
                height = p(278),
                tiles = compactTiles,
            )
        }
    }

    private fun populateCalendarList(ctx: Context, root: View, rows: List<WidgetRow>, dark: Boolean) {
        val list = root.findViewById<ListView>(R.id.academic_widget_list) ?: return
        root.findViewById<View>(R.id.academic_widget_empty)?.visibility = View.GONE
        list.adapter = object : BaseAdapter() {
            override fun getCount() = rows.size
            override fun getItem(p: Int) = rows[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, convertView: View?, parent: ViewGroup): View {
                val v = LayoutInflater.from(ctx).inflate(R.layout.academic_widget_calendar_row, parent, false)
                val row = rows[p]
                val tone = WidgetDesignSystem.resolveEventTone(row.eventColorHex, row.colorKey, row.eventKind)
                val accent = Color.parseColor(if (dark) tone.dark.accent else tone.light.accent)
                v.findViewById<ImageView>(R.id.widget_calendar_bar).setColorFilter(accent)
                v.findViewById<TextView>(R.id.academic_widget_row_title).text = row.title
                v.findViewById<TextView>(R.id.academic_widget_row_detail).text = row.detail
                return v
            }
        }
    }

    private fun populateTimetableList(ctx: Context, root: View, rows: List<WidgetRow>, dark: Boolean) {
        val list = root.findViewById<ListView>(R.id.academic_widget_list) ?: return
        root.findViewById<View>(R.id.academic_widget_empty)?.visibility = View.GONE
        val layouts = intArrayOf(
            R.layout.widget_class_row_0, R.layout.widget_class_row_1, R.layout.widget_class_row_2, R.layout.widget_class_row_3,
            R.layout.widget_class_row_4, R.layout.widget_class_row_5, R.layout.widget_class_row_6, R.layout.widget_class_row_7,
        )
        list.adapter = object : BaseAdapter() {
            override fun getCount() = rows.size
            override fun getItem(p: Int) = rows[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, convertView: View?, parent: ViewGroup): View {
                val row = rows[p]
                val slot = row.color?.slot ?: 0
                val v = LayoutInflater.from(ctx).inflate(layouts[slot], parent, false)
                val ink = row.color?.let { WidgetColors.text(it, dark) } ?: Color.BLACK
                val barColor = Color.argb(165, Color.red(ink), Color.green(ink), Color.blue(ink))
                val detailColor = Color.argb(215, Color.red(ink), Color.green(ink), Color.blue(ink))
                v.findViewById<ImageView>(R.id.widget_row_bar)?.setColorFilter(barColor)
                v.findViewById<TextView>(R.id.academic_widget_row_title).apply {
                    text = row.title
                    setTextColor(ink)
                }
                v.findViewById<TextView>(R.id.academic_widget_row_detail).apply {
                    text = row.detail
                    setTextColor(detailColor)
                }
                v.findViewById<TextView>(R.id.widget_row_relative).apply {
                    text = row.relative
                    setTextColor(ink)
                }
                v.findViewById<android.widget.ProgressBar>(R.id.widget_row_progress).apply {
                    visibility = if (row.progress >= 0) View.VISIBLE else View.GONE
                    progress = row.progress.coerceAtLeast(0)
                }
                return v
            }
        }
    }

    private fun populateDeadlineList(ctx: Context, root: View, rows: List<DeadlineWidgetPresentation>, dark: Boolean) {
        val list = root.findViewById<ListView>(R.id.deadline_expanded_list) ?: return
        root.findViewById<View>(R.id.deadline_expanded_empty)?.visibility = View.GONE
        list.adapter = object : BaseAdapter() {
            override fun getCount() = rows.size
            override fun getItem(p: Int) = rows[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, convertView: View?, parent: ViewGroup): View {
                val item = rows[p]
                val v = LayoutInflater.from(ctx).inflate(R.layout.deadline_widget_row, parent, false)
                val badge = WidgetDesignSystem.urgencyBadge(item.urgency)
                val accentText = Color.parseColor(if (dark) badge.darkText else badge.lightText)
                v.findViewById<ImageView>(R.id.deadline_row_bar).setColorFilter(accentText)
                v.findViewById<TextView>(R.id.deadline_row_subject).text = item.item.subjectName
                v.findViewById<TextView>(R.id.deadline_row_meta).text = "${DeadlineWidgets.formatTaskTitle(item)} · ${item.dueShortText}"
                val badgeRes = when (item.urgency) {
                    DeadlineUrgency.CRITICAL -> R.drawable.widget_badge_critical
                    DeadlineUrgency.URGENT -> R.drawable.widget_badge_urgent
                    DeadlineUrgency.SOON -> R.drawable.widget_badge_soon
                    DeadlineUrgency.RELAXED -> R.drawable.widget_badge_relaxed
                }
                v.findViewById<TextView>(R.id.deadline_row_badge).apply {
                    text = item.countdownText
                    setTextColor(accentText)
                    setBackgroundResource(badgeRes)
                }
                return v
            }
        }
    }
}
