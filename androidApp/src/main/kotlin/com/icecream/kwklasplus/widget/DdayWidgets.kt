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
import android.os.Bundle
import android.widget.RemoteViews
import com.icecream.kwklasplus.R
import com.icecream.kwklasplus.appDependencies
import com.icecream.kwklasplus.appPreferences
import com.icecream.kwklasplus.core.academic.*
import com.icecream.kwklasplus.feature.auth.LoginFunnelStatus
import java.time.LocalDate

class DdayWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { DdayWidgets.render(context, manager, it) }
        AcademicWidgetScheduler.schedule(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        DdayWidgets.render(context, manager, id)
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        context.appDependencies.academicWidgets.ddayStore.unbindWidgets(ids)
        AcademicWidgetScheduler.schedule(context)
    }

    override fun onDisabled(context: Context) {
        AcademicWidgetScheduler.schedule(context)
    }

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
            DdayWidgets.renderAll(context)
            AcademicWidgetScheduler.schedule(context)
            AcademicWidgetScheduler.scheduleDate(context)
        }
    }
}

object DdayWidgets {
    private fun ids(context: Context): IntArray = AppWidgetManager.getInstance(context)
        .getAppWidgetIds(ComponentName(context, DdayWidget::class.java))

    fun hasAny(context: Context): Boolean = ids(context).isNotEmpty()

    fun renderAll(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        ids(context).forEach { id -> runCatching { render(context, manager, id) } }
    }

    fun render(context: Context, manager: AppWidgetManager, id: Int) {
        val options = manager.getAppWidgetOptions(id)
        val widthDp = AcademicWidgets.currentSize(context, options).first
        val views = buildViews(context, id, widthDp)
        manager.updateAppWidget(id, views)
    }

    internal fun buildViewsForItem(
        context: Context,
        id: Int,
        bound: DdayItem?,
        calendarEvents: List<CalendarEvent>?,
        today: String = LocalDate.now().toString(),
        setupIncomplete: Boolean = false,
        widthDp: Int = 165,
    ): RemoteViews {
        val wide = widthDp >= 250
        val views = RemoteViews(context.packageName, if (wide) R.layout.dday_widget_wide else R.layout.dday_widget)
        val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val editPending = openConfig(context, id)
        views.setOnClickPendingIntent(R.id.dday_widget_edit, editPending)

        if (setupIncomplete) {
            val defaultTheme = WidgetDesignSystem.ddayTheme(DdayColorPreset.BURGUNDY)
            val tint = Color.parseColor(if (dark) defaultTheme.darkSurfaceTint else defaultTheme.lightSurfaceTint)
            if (wide) {
                views.setInt(R.id.dday_widget_hero_bg, "setColorFilter", tint)
                views.setTextViewText(R.id.dday_widget_status, "")
            }
            views.setTextViewText(R.id.dday_widget_tag, "D-Day")
            views.setTextViewText(R.id.dday_widget_title, "설정을 완료해 주세요")
            views.setTextViewText(R.id.dday_widget_value, "—")
            views.setTextViewText(R.id.dday_widget_date, "앱을 열어 로그인 후 설정")
            views.setOnClickPendingIntent(R.id.dday_widget_root, openCalendarApp(context, id))
            return views
        }

        if (bound == null) {
            val defaultTheme = WidgetDesignSystem.ddayTheme(DdayColorPreset.BURGUNDY)
            val accent = Color.parseColor(if (dark) defaultTheme.darkAccent else defaultTheme.lightAccent)
            val tint = Color.parseColor(if (dark) defaultTheme.darkSurfaceTint else defaultTheme.lightSurfaceTint)
            views.setInt(R.id.dday_widget_dot, "setColorFilter", accent)
            views.setTextColor(R.id.dday_widget_tag, accent)
            views.setTextColor(R.id.dday_widget_value, accent)
            if (wide) {
                views.setInt(R.id.dday_widget_hero_bg, "setColorFilter", tint)
                views.setTextColor(R.id.dday_widget_status, accent)
                views.setTextViewText(R.id.dday_widget_status, "설정")
            }
            views.setTextViewText(R.id.dday_widget_tag, "D-Day")
            views.setTextViewText(R.id.dday_widget_title, "디데이를 설정해보세요")
            views.setTextViewText(R.id.dday_widget_value, "D-?")
            views.setTextViewText(R.id.dday_widget_date, "탭해서 일정 선택 · 직접 추가")
            views.setOnClickPendingIntent(R.id.dday_widget_root, editPending)
            return views
        }

        val resolved = DdayPolicy.resolveSelection(bound, calendarEvents)
        val presented = DdayPolicy.present(resolved, today)
        val theme = WidgetDesignSystem.ddayTheme(resolved.colorPreset)
        val accent = Color.parseColor(if (dark) theme.darkAccent else theme.lightAccent)
        val tint = Color.parseColor(if (dark) theme.darkSurfaceTint else theme.lightSurfaceTint)

        views.setInt(R.id.dday_widget_dot, "setColorFilter", accent)
        views.setTextColor(R.id.dday_widget_tag, accent)
        views.setTextColor(R.id.dday_widget_value, accent)
        if (wide) {
            views.setInt(R.id.dday_widget_hero_bg, "setColorFilter", tint)
            views.setTextColor(R.id.dday_widget_status, accent)
            views.setTextViewText(R.id.dday_widget_status, presented?.statusText ?: "")
        }
        views.setTextViewText(
            R.id.dday_widget_tag,
            if (resolved.source == DdaySourceKind.CALENDAR_EVENT) (if (wide) "캘린더 일정" else "캘린더") else (if (wide) "디데이" else "D-Day"),
        )
        views.setTextViewText(R.id.dday_widget_title, resolved.title)
        views.setTextViewText(R.id.dday_widget_value, presented?.badgeText ?: "D-Day")
        views.setTextViewText(R.id.dday_widget_date, presented?.formattedDate ?: resolved.targetDate)

        views.setOnClickPendingIntent(R.id.dday_widget_root, editPending)
        return views
    }

    private fun buildViews(context: Context, id: Int, widthDp: Int): RemoteViews {
        val setupIncomplete = LoginFunnelStatus.blocksHome(context.appPreferences.getString(LoginFunnelStatus.KEY, null))
        val runtime = context.appDependencies.academicWidgets
        val snapshot = runtime.snapshot()
        val storeState = runtime.ddayStore.read()
        val bound = storeState.androidBindings[id] ?: storeState.primarySelection
        return buildViewsForItem(context, id, bound, snapshot?.calendar, setupIncomplete = setupIncomplete, widthDp = widthDp)
    }

    private fun openConfig(context: Context, id: Int): PendingIntent = PendingIntent.getActivity(
        context,
        81000 + id,
        Intent(context, DdayWidgetConfigActivity::class.java).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun openCalendarApp(context: Context, id: Int): PendingIntent = PendingIntent.getActivity(
        context,
        82000 + id,
        Intent(context, WidgetEntryActivity::class.java)
            .setData(Uri.parse(WidgetDestination.CALENDAR.uri))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
