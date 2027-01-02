package com.icecream.kwklasplus.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.icecream.kwklasplus.LockActivity
import com.icecream.kwklasplus.appDependencies
import com.icecream.kwklasplus.core.academic.*
import com.icecream.kwklasplus.manager.AppLockManager
import com.icecream.kwklasplus.ui.theme.KlasButtonHeight
import com.icecream.kwklasplus.ui.theme.KlasControlShape
import com.icecream.kwklasplus.ui.theme.KlasPlusTheme
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

class DdayWidgetConfigActivity : AppCompatActivity() {
    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private var unlocked by mutableStateOf(false)
    private var lockPromptPending = false

    private val unlockLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        lockPromptPending = false
        if (result.resultCode == RESULT_OK && AppLockManager.isUnlocked) {
            unlocked = true
        } else {
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setResult(RESULT_CANCELED)
        val rawWidgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val validIds = AppWidgetManager.getInstance(this).getAppWidgetIds(ComponentName(this, DdayWidget::class.java))
        appWidgetId = if (rawWidgetId in validIds) rawWidgetId else AppWidgetManager.INVALID_APPWIDGET_ID

        ensureUnlocked()

        setContent {
            KlasPlusTheme {
                if (unlocked) {
                    DdayConfigScreen(
                        appWidgetId = appWidgetId,
                        onSelect = { item -> applySelection(item) },
                        onClose = { finish() },
                    )
                } else {
                    Surface(Modifier.fillMaxSize()) {}
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        ensureUnlocked()
    }

    private fun ensureUnlocked() {
        if (AppLockManager.isAppLockEnabled(this) && !AppLockManager.isUnlocked) {
            unlocked = false
            if (!lockPromptPending) {
                lockPromptPending = true
                unlockLauncher.launch(Intent(this, LockActivity::class.java).putExtra("MODE", "UNLOCK"))
            }
        } else {
            unlocked = true
        }
    }

    private fun applySelection(item: DdayItem) {
        val runtime = appDependencies.academicWidgets
        val owner = runtime.currentOwnerHash()
        val id = appWidgetId
        if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
            runtime.ddayStore.bindWidget(id, item, owner)
            DdayWidgets.render(this, AppWidgetManager.getInstance(this), id)
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        } else {
            val state = runtime.ddayStore.read()
            runtime.ddayStore.write(state.copy(owner = owner, primarySelection = item))
            DdayWidgets.renderAll(this)
            setResult(RESULT_OK)
        }
        AcademicWidgetScheduler.schedule(this)
        finish()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun DdayConfigScreen(
        appWidgetId: Int,
        onSelect: (DdayItem) -> Unit,
        onClose: () -> Unit,
    ) {
        val runtime = appDependencies.academicWidgets
        val today = remember { LocalDate.now().toString() }
        var tab by remember { mutableIntStateOf(0) }
        var calendarEvents by remember { mutableStateOf(DdayPolicy.selectableCalendarEvents(runtime.snapshot()?.calendar.orEmpty(), today)) }
        var storeState by remember { mutableStateOf(runtime.ddayStore.read()) }
        var refreshing by remember { mutableStateOf(false) }

        LaunchedEffect(Unit) {
            val currentMonth = today.take(7)
            val hasFutureMonths = calendarEvents.any { it.targetDate.take(7) > currentMonth }
            if ((calendarEvents.isEmpty() || !hasFutureMonths) && runtime.needsMultiMonthCalendarSync()) {
                refreshing = true
                runtime.syncCalendar(force = true, foregroundRefresh = true)
                calendarEvents = DdayPolicy.selectableCalendarEvents(runtime.snapshot()?.calendar.orEmpty(), today)
                refreshing = false
            }
        }

        val currentBinding = storeState.androidBindings[appWidgetId] ?: storeState.primarySelection
        var customTitle by remember { mutableStateOf("") }
        var customDate by remember { mutableStateOf(LocalDate.now().plusDays(7)) }
        var selectedPreset by remember { mutableStateOf(currentBinding?.colorPreset ?: DdayColorPreset.BURGUNDY) }
        var showDatePicker by remember { mutableStateOf(false) }

        val previewItem = remember(tab, customTitle, customDate, selectedPreset, currentBinding, calendarEvents) {
            if (tab == 1) {
                DdayItem(
                    id = "preview",
                    title = customTitle.trim().ifEmpty { "직접 추가한 디데이" },
                    targetDate = customDate.toString(),
                    source = DdaySourceKind.CUSTOM,
                    colorPreset = selectedPreset,
                )
            } else {
                val base = currentBinding ?: calendarEvents.firstOrNull() ?: DdayItem(
                    id = "preview",
                    title = "일정을 선택해보세요",
                    targetDate = LocalDate.now().plusDays(14).toString(),
                    source = DdaySourceKind.CALENDAR_EVENT,
                    colorPreset = selectedPreset,
                )
                base.copy(colorPreset = selectedPreset)
            }
        }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("디데이 위젯 설정", fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(Icons.Outlined.Close, contentDescription = "닫기")
                        }
                    },
                    actions = {
                        if (currentBinding != null && selectedPreset != currentBinding.colorPreset) {
                            TextButton(onClick = { onSelect(currentBinding.copy(colorPreset = selectedPreset)) }) {
                                Text("색상 적용", fontWeight = FontWeight.Bold)
                            }
                        }
                    },
                )
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp),
            ) {
                DdayLivePreviewCard(item = previewItem, today = today)
                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        "강조 색상",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DdayColorPreset.entries.forEach { preset ->
                            val theme = WidgetDesignSystem.ddayTheme(preset)
                            val swatch = Color(android.graphics.Color.parseColor(theme.lightAccent))
                            val selected = preset == selectedPreset
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .border(
                                        width = if (selected) 2.5.dp else 0.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                        shape = CircleShape,
                                    )
                                    .clickable { selectedPreset = preset },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (selected) {
                                    Icon(
                                        Icons.Outlined.Check,
                                        contentDescription = preset.displayName,
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))

                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                    ) { Text("캘린더 일정") }
                    SegmentedButton(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                    ) { Text("직접 추가") }
                }

                Spacer(Modifier.height(12.dp))

                if (tab == 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "오늘부터 6개월 내 일정을 시작일 기준으로 선택해요",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            enabled = !refreshing,
                            onClick = {
                                refreshing = true
                                lifecycleScope.launch {
                                    runtime.syncCalendar(force = true, foregroundRefresh = true)
                                    calendarEvents = DdayPolicy.selectableCalendarEvents(runtime.snapshot()?.calendar.orEmpty(), today)
                                    refreshing = false
                                }
                            },
                        ) {
                            Text(if (refreshing) "불러오는 중…" else "새로고침")
                        }
                    }

                    if (calendarEvents.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    Icons.Outlined.CalendarMonth,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(36.dp),
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "불러온 캘린더 일정이 없어요.\n상단의 새로고침을 누르거나 직접 추가해보세요.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        val upcomingEvents = remember(calendarEvents, today) {
                            calendarEvents.filter { it.targetDate >= today }
                        }
                        val pastEvents = remember(calendarEvents, today) {
                            calendarEvents.filter { it.targetDate < today }
                        }
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 20.dp),
                        ) {
                            if (upcomingEvents.isNotEmpty()) {
                                item(key = "section_upcoming") {
                                    Text(
                                        "다가오는 일정",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                                items(upcomingEvents, key = { it.id }) { event ->
                                    DdayOptionRow(
                                        item = event.copy(colorPreset = selectedPreset),
                                        today = today,
                                        selected = currentBinding?.id == event.id,
                                        onClick = { onSelect(event.copy(colorPreset = selectedPreset)) },
                                    )
                                }
                            }
                            if (pastEvents.isNotEmpty()) {
                                item(key = "section_past") {
                                    Text(
                                        "지난 일정",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = if (upcomingEvents.isNotEmpty()) 8.dp else 2.dp),
                                    )
                                }
                                items(pastEvents, key = { it.id }) { event ->
                                    DdayOptionRow(
                                        item = event.copy(colorPreset = selectedPreset),
                                        today = today,
                                        selected = currentBinding?.id == event.id,
                                        onClick = { onSelect(event.copy(colorPreset = selectedPreset)) },
                                    )
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = 24.dp),
                    ) {
                        item {
                            Text(
                                "캘린더에 등록되지 않는 위젯 전용 디데이를 바로 추가해요",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        item {
                            OutlinedTextField(
                                value = customTitle,
                                onValueChange = { customTitle = it.take(40) },
                                shape = KlasControlShape,
                                label = { Text("디데이 제목") },
                                placeholder = { Text("예: 중간고사, 토익 시험, 종강") },
                                trailingIcon = {
                                    if (customTitle.isNotEmpty()) {
                                        IconButton(onClick = { customTitle = "" }) {
                                            Box(
                                                modifier = Modifier
                                                    .size(22.dp)
                                                    .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Close,
                                                    contentDescription = "지우기",
                                                    modifier = Modifier.size(14.dp),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        item {
                            OutlinedCard(
                                modifier = Modifier.fillMaxWidth().clickable { showDatePicker = true },
                                shape = KlasControlShape,
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column {
                                        Text("목표 날짜", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(
                                            DdayPolicy.formatDate(customDate.toString()),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    Icon(Icons.Outlined.CalendarMonth, contentDescription = "날짜 선택")
                                }
                            }
                        }
                        item {
                            Button(
                                enabled = customTitle.trim().isNotEmpty(),
                                onClick = {
                                    val created = DdayPolicy.createCustom(
                                        id = "custom:${UUID.randomUUID()}",
                                        title = customTitle,
                                        targetDate = customDate.toString(),
                                        colorPreset = selectedPreset,
                                    ) ?: return@Button
                                    storeState = runtime.ddayStore.saveCustomItem(created, runtime.currentOwnerHash())
                                    onSelect(created)
                                },
                                modifier = Modifier.fillMaxWidth().height(KlasButtonHeight),
                                shape = KlasControlShape,
                            ) {
                                Text("저장하고 위젯에 적용", fontWeight = FontWeight.SemiBold)
                            }
                        }
                        if (storeState.customItems.isNotEmpty()) {
                            item {
                                Text(
                                    "저장된 디데이",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                            }
                            items(storeState.customItems, key = { it.id }) { item ->
                                DdayOptionRow(
                                    item = item,
                                    today = today,
                                    selected = currentBinding?.id == item.id,
                                    onClick = { onSelect(item.copy(colorPreset = selectedPreset)) },
                                    onDelete = {
                                        storeState = runtime.ddayStore.deleteCustomItem(item.id)
                                        DdayWidgets.renderAll(this@DdayWidgetConfigActivity)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showDatePicker) {
            val initialMillis = customDate.atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()
            val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
            DatePickerDialog(
                onDismissRequest = { showDatePicker = false },
                confirmButton = {
                    TextButton(onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            customDate = Instant.ofEpochMilli(millis).atZone(ZoneId.of("UTC")).toLocalDate()
                        }
                        showDatePicker = false
                    }) { Text("확인") }
                },
                dismissButton = {
                    TextButton(onClick = { showDatePicker = false }) { Text("취소") }
                },
            ) {
                DatePicker(state = pickerState)
            }
        }
    }

    @Composable
    private fun DdayLivePreviewCard(item: DdayItem, today: String) {
        val dark = isSystemInDarkTheme()
        val theme = WidgetDesignSystem.ddayTheme(item.colorPreset)
        val accent = Color(android.graphics.Color.parseColor(if (dark) theme.darkAccent else theme.lightAccent))
        val presented = DdayPolicy.present(item, today)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = if (dark) Color(0xFF1A171A) else Color.White,
            tonalElevation = 2.dp,
            shadowElevation = 2.dp,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (item.source == DdaySourceKind.CALENDAR_EVENT) "캘린더" else "D-Day",
                            color = accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        presented?.formattedDate ?: item.targetDate,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    presented?.badgeText ?: "D-Day",
                    color = accent,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
    }

    @Composable
    private fun DdayOptionRow(
        item: DdayItem,
        today: String,
        selected: Boolean,
        onClick: () -> Unit,
        onDelete: (() -> Unit)? = null,
    ) {
        val dark = isSystemInDarkTheme()
        val theme = WidgetDesignSystem.ddayTheme(item.colorPreset)
        val accent = Color(android.graphics.Color.parseColor(if (dark) theme.darkAccent else theme.lightAccent))
        val tint = Color(android.graphics.Color.parseColor(if (dark) theme.darkSurfaceTint else theme.lightSurfaceTint))
        val presented = DdayPolicy.present(item, today)

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onClick)
                .border(
                    width = if (selected) 1.5.dp else 0.dp,
                    color = if (selected) accent else Color.Transparent,
                    shape = RoundedCornerShape(14.dp),
                ),
            color = if (selected) tint.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(4.dp).height(34.dp).clip(RoundedCornerShape(99.dp)).background(accent))
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        item.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        presented?.formattedDate ?: item.targetDate,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    presented?.badgeText ?: "",
                    color = accent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                if (onDelete != null) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "삭제", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
