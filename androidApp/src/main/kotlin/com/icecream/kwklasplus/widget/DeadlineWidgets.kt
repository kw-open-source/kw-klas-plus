package com.icecream.kwklasplus.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.icecream.kwklasplus.AppPrefs
import com.icecream.kwklasplus.R
import com.icecream.kwklasplus.appDependencies
import com.icecream.kwklasplus.appPreferences
import com.icecream.kwklasplus.core.academic.*
import com.icecream.kwklasplus.feature.auth.LoginFunnelStatus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class DeadlineWidgetVariant { COMPACT, EXPANDED }

open class DeadlineWidgetProvider(private val variant: DeadlineWidgetVariant) : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { DeadlineWidgets.render(context, manager, it, variant) }
        AcademicWidgetScheduler.schedule(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        DeadlineWidgets.render(context, manager, id, variant)
    }

    override fun onDeleted(context: Context, ids: IntArray) = AcademicWidgetScheduler.schedule(context)
    override fun onDisabled(context: Context) = AcademicWidgetScheduler.schedule(context)

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action in setOf(
                Intent.ACTION_DATE_CHANGED,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_MY_PACKAGE_REPLACED,
            )
        ) {
            DeadlineWidgets.renderAll(context)
            AcademicWidgetScheduler.schedule(context)
            AcademicWidgetScheduler.scheduleDate(context)
        }
    }
}

class DeadlineWidget : DeadlineWidgetProvider(DeadlineWidgetVariant.COMPACT)
class DeadlineExpandedWidget : DeadlineWidgetProvider(DeadlineWidgetVariant.EXPANDED)

object DeadlineWidgets {
    private fun provider(variant: DeadlineWidgetVariant) = when (variant) {
        DeadlineWidgetVariant.COMPACT -> DeadlineWidget::class.java
        DeadlineWidgetVariant.EXPANDED -> DeadlineExpandedWidget::class.java
    }

    private fun ids(context: Context, variant: DeadlineWidgetVariant): IntArray =
        AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, provider(variant)))

    fun hasAny(context: Context): Boolean =
        DeadlineWidgetVariant.entries.any { ids(context, it).isNotEmpty() }

    fun renderAll(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        DeadlineWidgetVariant.entries.forEach { variant ->
            ids(context, variant).forEach { id ->
                runCatching { render(context, manager, id, variant) }
            }
        }
    }

    fun render(context: Context, manager: AppWidgetManager, id: Int, variant: DeadlineWidgetVariant) {
        val views = if (variant == DeadlineWidgetVariant.COMPACT) {
            buildCompactViews(context, id)
        } else {
            buildExpandedViews(context, id)
        }
        manager.updateAppWidget(id, views)
        if (variant == DeadlineWidgetVariant.EXPANDED) {
            manager.notifyAppWidgetViewDataChanged(id, R.id.deadline_expanded_list)
        }
    }

    internal data class LoadedDeadlines(
        val items: List<DeadlineWidgetPresentation>,
        val ready: Boolean,
        val emptyMessage: String,
        val updatedLabel: String,
    )

    internal fun load(context: Context, nowMillis: Long = System.currentTimeMillis()): LoadedDeadlines {
        val setupIncomplete = LoginFunnelStatus.blocksHome(context.appPreferences.getString(LoginFunnelStatus.KEY, null))
        val signedOut = context.appPreferences.getString(AppPrefs.KW_ID, "").isNullOrBlank()
        val snapshot = context.appDependencies.academicWidgets.snapshot()
        if (setupIncomplete) return LoadedDeadlines(emptyList(), false, "설정을 완료해 주세요", "")
        if (signedOut) return LoadedDeadlines(emptyList(), false, "로그인해주세요", "")
        val deadlines = snapshot?.deadlines
            ?: return LoadedDeadlines(emptyList(), false, "앱을 열어 할 일을 불러와주세요", "")
        val upcoming = DeadlineWidgetPolicy.upcoming(deadlines, nowMillis)
            .map { DeadlineWidgetPolicy.present(it, nowMillis) }
        val updated = if (snapshot.deadlinesFetchedAt > 0L) {
            "업데이트 " + Instant.ofEpochMilli(snapshot.deadlinesFetchedAt)
                .atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("a h시 mm분", Locale.KOREAN))
        } else ""
        return LoadedDeadlines(upcoming, true, "남은 할 일이 없어요", updated)
    }

    internal fun buildCompactViews(context: Context, id: Int, loaded: LoadedDeadlines = load(context)): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.deadline_widget_compact)
        views.setOnClickPendingIntent(R.id.deadline_compact_root, openApp(context, id))
        views.setTextViewText(R.id.deadline_compact_updated, loaded.updatedLabel)

        val first = loaded.items.firstOrNull()
        if (!loaded.ready || first == null) {
            views.setInt(R.id.deadline_compact_root, "setBackgroundResource", R.drawable.widget_urgency_relaxed)
            views.setTextViewText(R.id.deadline_compact_subject, "남은 할 일")
            views.setViewVisibility(R.id.deadline_compact_more, View.GONE)
            views.setViewVisibility(R.id.deadline_compact_check, if (loaded.ready) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.deadline_compact_title, if (loaded.ready) View.GONE else View.VISIBLE)
            if (!loaded.ready) views.setTextViewText(R.id.deadline_compact_title, loaded.emptyMessage)
            views.setViewVisibility(R.id.deadline_compact_label, View.GONE)
            views.setTextViewText(R.id.deadline_compact_countdown, if (loaded.ready) "완료" else "—")
            views.setViewVisibility(R.id.deadline_compact_countdown, View.VISIBLE)
            views.setViewVisibility(R.id.deadline_compact_chronometer, View.GONE)
            views.setViewVisibility(R.id.deadline_compact_done_sub, if (loaded.ready) View.VISIBLE else View.GONE)
            return views
        }

        views.setViewVisibility(R.id.deadline_compact_check, View.GONE)
        views.setViewVisibility(R.id.deadline_compact_title, View.VISIBLE)
        views.setViewVisibility(R.id.deadline_compact_label, View.VISIBLE)
        views.setViewVisibility(R.id.deadline_compact_done_sub, View.GONE)

        val bgRes = when (first.urgency) {
            DeadlineUrgency.CRITICAL -> R.drawable.widget_urgency_critical
            DeadlineUrgency.URGENT -> R.drawable.widget_urgency_urgent
            DeadlineUrgency.SOON -> R.drawable.widget_urgency_soon
            DeadlineUrgency.RELAXED -> R.drawable.widget_urgency_relaxed
        }
        views.setInt(R.id.deadline_compact_root, "setBackgroundResource", bgRes)
        views.setTextViewText(R.id.deadline_compact_subject, first.item.subjectName)
        val displayTitle = formatTaskTitle(first)
        views.setTextViewText(R.id.deadline_compact_title, displayTitle)

        val extraCount = loaded.items.size - 1
        if (extraCount > 0) {
            views.setViewVisibility(R.id.deadline_compact_more, View.VISIBLE)
            views.setTextViewText(R.id.deadline_compact_more, "+$extraCount")
        } else {
            views.setViewVisibility(R.id.deadline_compact_more, View.GONE)
        }
        views.setTextViewText(R.id.deadline_compact_label, "마감까지")

        if (first.isUnder24Hours && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val base = SystemClock.elapsedRealtime() + first.remainingMillis
            views.setViewVisibility(R.id.deadline_compact_countdown, View.GONE)
            views.setViewVisibility(R.id.deadline_compact_chronometer, View.VISIBLE)
            views.setChronometerCountDown(R.id.deadline_compact_chronometer, true)
            views.setChronometer(R.id.deadline_compact_chronometer, base, "%s", true)
        } else {
            views.setViewVisibility(R.id.deadline_compact_chronometer, View.GONE)
            views.setViewVisibility(R.id.deadline_compact_countdown, View.VISIBLE)
            views.setTextViewText(R.id.deadline_compact_countdown, first.countdownText)
        }
        return views
    }

    @Suppress("DEPRECATION")
    internal fun buildExpandedViews(context: Context, id: Int, loaded: LoadedDeadlines = load(context)): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.deadline_widget_expanded)
        val open = openApp(context, id)
        views.setOnClickPendingIntent(R.id.deadline_expanded_root, open)
        views.setPendingIntentTemplate(R.id.deadline_expanded_list, open)
        views.setTextViewText(R.id.deadline_expanded_updated, loaded.updatedLabel)
        views.setTextViewText(R.id.deadline_expanded_empty, loaded.emptyMessage)
        if (loaded.ready && loaded.items.isNotEmpty()) {
            views.setViewVisibility(R.id.deadline_expanded_count, View.VISIBLE)
            views.setTextViewText(R.id.deadline_expanded_count, loaded.items.size.toString())
        } else {
            views.setViewVisibility(R.id.deadline_expanded_count, View.GONE)
        }
        views.setRemoteAdapter(
            R.id.deadline_expanded_list,
            Intent(context, DeadlineWidgetListService::class.java).apply {
                data = Uri.parse("klas-widget://deadlines/$id")
            },
        )
        views.setEmptyView(R.id.deadline_expanded_list, R.id.deadline_expanded_empty)
        return views
    }

    internal fun formatTaskTitle(item: DeadlineWidgetPresentation): String {
        val clean = item.item.title.trim()
        return when {
            clean.isEmpty() || clean == item.kindLabel -> item.kindLabel
            clean.contains(item.kindLabel) -> clean
            else -> "${item.kindLabel} · $clean"
        }
    }

    private fun openApp(context: Context, id: Int): PendingIntent = PendingIntent.getActivity(
        context,
        83000 + id,
        Intent(context, WidgetEntryActivity::class.java)
            .setData(Uri.parse(WidgetDestination.DEADLINES.uri))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

class DeadlineWidgetListService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = object : RemoteViewsFactory {
        private var items = emptyList<DeadlineWidgetPresentation>()

        override fun onCreate() = onDataSetChanged()
        override fun onDataSetChanged() {
            items = DeadlineWidgets.load(applicationContext).items
        }
        override fun onDestroy() {
            items = emptyList()
        }
        override fun getCount(): Int = items.size
        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount(): Int = 1
        override fun getItemId(position: Int): Long = position.toLong()
        override fun hasStableIds(): Boolean = false

        override fun getViewAt(position: Int): RemoteViews? = items.getOrNull(position)?.let { item ->
            val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            val badge = WidgetDesignSystem.urgencyBadge(item.urgency)
            val accentText = Color.parseColor(if (dark) badge.darkText else badge.lightText)
            val badgeRes = when (item.urgency) {
                DeadlineUrgency.CRITICAL -> R.drawable.widget_badge_critical
                DeadlineUrgency.URGENT -> R.drawable.widget_badge_urgent
                DeadlineUrgency.SOON -> R.drawable.widget_badge_soon
                DeadlineUrgency.RELAXED -> R.drawable.widget_badge_relaxed
            }
            RemoteViews(packageName, R.layout.deadline_widget_row).apply {
                setInt(R.id.deadline_row_bar, "setColorFilter", accentText)
                setTextViewText(R.id.deadline_row_subject, item.item.subjectName)
                val titlePart = DeadlineWidgets.formatTaskTitle(item)
                setTextViewText(R.id.deadline_row_meta, "$titlePart · ${item.dueShortText}")
                if (item.isUnder24Hours && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    val base = SystemClock.elapsedRealtime() + item.remainingMillis
                    setViewVisibility(R.id.deadline_row_badge, View.GONE)
                    setViewVisibility(R.id.deadline_row_chronometer, View.VISIBLE)
                    setChronometerCountDown(R.id.deadline_row_chronometer, true)
                    setChronometer(R.id.deadline_row_chronometer, base, "%s", true)
                    setTextColor(R.id.deadline_row_chronometer, accentText)
                    setInt(R.id.deadline_row_chronometer, "setBackgroundResource", badgeRes)
                } else {
                    setViewVisibility(R.id.deadline_row_chronometer, View.GONE)
                    setViewVisibility(R.id.deadline_row_badge, View.VISIBLE)
                    setTextViewText(R.id.deadline_row_badge, item.countdownText)
                    setTextColor(R.id.deadline_row_badge, accentText)
                    setInt(R.id.deadline_row_badge, "setBackgroundResource", badgeRes)
                }
                setOnClickFillInIntent(R.id.deadline_row_root, Intent())
            }
        }
    }
}
