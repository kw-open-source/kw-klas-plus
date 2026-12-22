package com.icecream.kwklasplus.notification

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import com.icecream.kwklasplus.ui.theme.KlasControlShape
import com.icecream.kwklasplus.ui.theme.KlasButtonHeight
import java.text.Normalizer
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.icecream.kwklasplus.core.notification.*

private enum class NoticePage(val title: String, val description: String) {
    MAIN("공지사항 알림", NoticeCopy.overview),
    CATEGORIES("학교 전체 공지", NoticeCopy.categories),
    SCOPE("키워드 적용 범위", NoticeCopy.scope),
}

private class NoticeScreenState(controller: NoticeController) {
    val prefs = controller.prefs
    val categories = controller.categories
    val boards = controller.boards
    val scopeBoards = boards.sortedByDescending { it.boardId == "kw" }
    val busy = controller.busy
    val error = controller.error
    val canRetry = controller.canRetry
    val needsCatalog get() = categories.isEmpty() && error != null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NoticeSettingsScreen(
    controller: NoticeController,
    configured: Boolean,
    denied: Boolean,
    enable: (Boolean) -> Unit,
    openSettings: () -> Unit,
    close: () -> Unit,
    initialKeyword: String = "",
    onCatalogReady: () -> Unit = {},
) {
    var state by remember(controller) { mutableStateOf(NoticeScreenState(controller)) }
    DisposableEffect(controller) {
        val observer = { state = NoticeScreenState(controller) }
        controller.changed = observer
        observer()
        onDispose { if (controller.changed === observer) controller.changed = null }
    }
    var page by rememberSaveable { mutableStateOf(NoticePage.MAIN) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var pending by rememberSaveable { mutableStateOf(initialKeyword) }
    LaunchedEffect(state.busy, state.prefs.enabled, pending) {
        if (pending.isNotEmpty() && state.prefs.enabled && !state.busy && state.prefs.keywords.size < 10) {
            adding = true
        }
    }
    val mainScroll = rememberScrollState()
    LaunchedEffect(state.busy, state.categories.isEmpty()) {
        if (!state.busy && state.categories.isNotEmpty()) onCatalogReady()
    }
    val errors = remember { SnackbarHostState() }
    LaunchedEffect(state.error, state.busy) {
        errors.currentSnackbarData?.dismiss()
        val error = state.error ?: return@LaunchedEffect
        if (!state.busy && !state.needsCatalog) {
            val retry = if (state.canRetry) "다시 시도하기" else null
            val result = errors.showSnackbar(error, actionLabel = retry, duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) controller.retryFailure()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(NoticePage.MAIN.title) },
                navigationIcon = {
                    IconButton(onClick = close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로") }
                },
            )
        },
        snackbarHost = { if (page == NoticePage.MAIN) SnackbarHost(errors) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(mainScroll).padding(horizontal = 16.dp)) {
            Text(NoticePage.MAIN.description, Modifier.padding(top = 8.dp, bottom = 16.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (state.needsCatalog) {
                Text(state.error.orEmpty(), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = controller::refresh, enabled = !state.busy) { Text("다시 시도하기") }
            }
            val p = state.prefs
            NoticeGroup {
                NoticeSwitch("공지사항 알림 받기", p.enabled,
                    !state.busy && (p.enabled || configured && state.categories.isNotEmpty()), enable)
            }
            if (!configured) Text(NoticeCopy.unavailable, Modifier.padding(16.dp))
            if (denied) {
                Text("기기 설정에서 알림을 허용해 주세요.", Modifier.padding(top = 12.dp))
                TextButton(onClick = openSettings) { Text("알림 설정 열기") }
            }
            if (p.enabled) {
                Subscriptions(state, controller, expanded, { expanded = !expanded }) { page = NoticePage.CATEGORIES }
                Keywords(state, controller, { adding = true }) { page = NoticePage.SCOPE }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (page != NoticePage.MAIN) {
        val dismiss = { page = NoticePage.MAIN }
        ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(page.title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = dismiss) { Text("완료") }
            }
            Box(Modifier.fillMaxWidth()) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(page.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(16.dp))
                    val p = state.prefs
                    when (page) {
                        NoticePage.MAIN -> Unit
                        NoticePage.CATEGORIES -> {
                            val all = state.categories.all { it.topic in p.selected }
                            SelectionAction(if (all) "전체 해제" else "전체 선택", !state.busy && state.categories.isNotEmpty()) {
                                controller.selectAllCategories(!all)
                            }
                            NoticeGroup {
                                state.categories.forEach { item ->
                                    NoticeCheckbox(item.name, item.topic in p.selected, !state.busy) { controller.toggle(item.topic) }
                                }
                            }
                        }
                        NoticePage.SCOPE -> {
                            SelectionAction("기본 설정으로 되돌리기", !state.busy, controller::resetScope)
                            val ids = p.scopeIds()
                            NoticeGroup {
                                state.scopeBoards.forEach { board ->
                                    NoticeCheckbox(board.name, board.boardId in ids, !state.busy) { controller.scope(board.boardId) }
                                }
                            }
                        }
                    }
                }
                SnackbarHost(errors, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
    if (adding) KeywordSheet(pending, onDismiss = { pending = ""; adding = false }, onAdd = controller::add)
}

@Composable
private fun Subscriptions(
    state: NoticeScreenState, controller: NoticeController, expanded: Boolean,
    toggleExpanded: () -> Unit, openCategories: () -> Unit,
) {
    val p = state.prefs
    SectionTitle("구독 중인 공지")
    NoticeGroup {
        val count = state.categories.count { it.topic in p.selected }
        NavigationRow("학교 전체 공지", "${count}개 유형", openCategories)
        NoticeSwitch("학교 전체 공지 수정 알림 받기", p.updates, !state.busy, controller::updates)
        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        state.boards.filter { it.boardId != "kw" && (expanded || it.boardId in p.mine || it.boardId in p.selected) }.forEach { board ->
            val subtitle = when {
                board.boardId !in p.mine -> null
                board.kind == "college" -> "내 단과대학"
                else -> "내 학과"
            }
            key(board.boardId) {
                NoticeSwitch(board.name, board.boardId in p.selected, !state.busy, { controller.toggle(board.boardId) }, subtitle)
            }
        }
        TextButton(onClick = toggleExpanded, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text(if (expanded) "접기" else "모든 학과·단과대 보기")
        }
    }
}

@Composable
private fun Keywords(
    state: NoticeScreenState, controller: NoticeController, add: () -> Unit, openScope: () -> Unit,
) {
    val p = state.prefs
    SectionTitle("관심 키워드  ${p.keywords.size}/10")
    NoticeGroup {
        Text(NoticeCopy.keywords, Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            p.keywords.forEach { item ->
                InputChip(false, { controller.remove(item.keyword) }, { Text(item.keyword) }, enabled = !state.busy,
                    trailingIcon = { Icon(Icons.Default.Close, "${item.keyword} 삭제", Modifier.size(18.dp)) })
            }
            AssistChip(add, { Text("키워드 추가") }, enabled = !state.busy && p.keywords.size < 10,
                leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(18.dp)) })
        }
        val ids = p.scopeIds()
        NavigationRow("키워드 적용 범위", state.scopeBoards.filter { it.boardId in ids }.joinToString(" · ") { it.name }, openScope)
    }
}

private val keywordWhitespace = Regex("""[\s\p{Z}]+""")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KeywordSheet(initial: String, onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var word by rememberSaveable { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val count = Normalizer.normalize(word, Normalizer.Form.NFKC).lowercase().replace(keywordWhitespace, "").length
    val submit = {
        if (count in 2..20) {
            onAdd(word)
            onDismiss()
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("관심 키워드 추가", style = MaterialTheme.typography.titleLarge)
            Text(NoticeCopy.keywordHelp, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                value = word,
                onValueChange = { if (it.length <= 100) word = it },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                shape = KlasControlShape,
                label = { Text("키워드") },
                supportingText = { Text("공백 제외 2~20자") },
                trailingIcon = { Text("$count/20", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium) },
                isError = count > 20,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
            )
            Button(onClick = submit, enabled = count in 2..20, shape = KlasControlShape,
                modifier = Modifier.fillMaxWidth().heightIn(min = KlasButtonHeight)) { Text("추가") }
        }
        LaunchedEffect(sheetState) {
            snapshotFlow {
                sheetState.currentValue == SheetValue.Expanded && sheetState.targetValue == SheetValue.Expanded
            }.first { it }
            focus.requestFocus()
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, Modifier.padding(start = 4.dp, top = 24.dp, bottom = 8.dp),
        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun NoticeGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
private fun SelectionAction(text: String, enabled: Boolean, action: () -> Unit) {
    FilledTonalButton(onClick = action, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text(text) }
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun NavigationRow(title: String, summary: String, open: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(summary) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.clickable(role = Role.Button, onClick = open),
    )
}

@Composable
private fun NoticeSwitch(label: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit, subtitle: String? = null) {
    ListItem(
        headlineContent = { Text(label) },
        supportingContent = subtitle?.let { { Text(it) } },
        trailingContent = {
            Switch(checked, null, enabled = enabled, colors = SwitchDefaults.colors(
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                disabledCheckedTrackColor = MaterialTheme.colorScheme.primary,
                disabledCheckedThumbColor = MaterialTheme.colorScheme.onPrimary,
            ))
        },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = change),
    )
}

@Composable
private fun NoticeCheckbox(label: String, checked: Boolean, enabled: Boolean, toggle: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { Checkbox(checked, null, enabled = enabled) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = { toggle() }),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NoticePromptSheet(messaging: NoticeMessaging) {
    var visible by rememberSaveable { mutableStateOf(messaging.shouldOfferPrompt()) }
    if (!visible) return
    val context = androidx.compose.ui.platform.LocalContext.current
    ModalBottomSheet(onDismissRequest = { visible = false }) {
        LaunchedEffect(Unit) { messaging.markPromptSeen() }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 16.dp)) {
            Text(NoticeCopy.promptTitle, style = MaterialTheme.typography.titleLarge)
            Text(NoticeCopy.promptDetail, Modifier.padding(top = 12.dp, bottom = 24.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = {
                visible = false
                context.startActivity(android.content.Intent(context, NoticeSettingsActivity::class.java)
                    .putExtra(NoticeSettingsActivity.ENABLE_ON_ENTRY, true))
            }, modifier = Modifier.fillMaxWidth().heightIn(min = KlasButtonHeight), shape = KlasControlShape) {
                Text(NoticeCopy.promptAction)
            }
            TextButton(onClick = { visible = false }, modifier = Modifier.fillMaxWidth()) { Text("나중에") }
        }
    }
}
