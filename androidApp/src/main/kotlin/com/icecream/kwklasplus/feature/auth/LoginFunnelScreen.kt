package com.icecream.kwklasplus.feature.auth

import com.icecream.kwklasplus.ui.onboarding.*
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import com.icecream.kwklasplus.core.demo.DemoSession
import com.icecream.kwklasplus.core.notification.NoticeCopy
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.icecream.kwklasplus.ui.theme.KlasControlShape
import com.icecream.kwklasplus.ui.theme.KlasButtonHeight
import com.icecream.kwklasplus.ui.theme.klasInverseButtonColors
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal enum class LoginFunnelStep { StudentId, Password, Authenticating, Library, AppLock, Notifications, Agreements, Complete }

internal data class LoginFunnelUiState(
    val step: LoginFunnelStep,
    val studentId: String,
    val password: String,
    val libraryPassword: String,
    val libraryPhone: String,
    val error: String?,
    val appLockEnabled: Boolean = false,
    val canConfigureAppLock: Boolean = false,
    val settingsReady: Boolean = false,
    val settingsRefreshFailed: Boolean = false,
    val settingsBusy: Boolean = false,
    val deadlineNotificationsEnabled: Boolean = false,
    val noticeNotificationsEnabled: Boolean = false,
)

@OptIn(ExperimentalAnimationApi::class)
@Composable
internal fun LoginFunnelScreen(
    state: LoginFunnelUiState,
    onStudentIdChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onLibraryPasswordChange: (String) -> Unit,
    onLibraryPhoneChange: (String) -> Unit,
    onContinue: () -> Unit,
    onBack: () -> Unit,
    onSkipLibrary: () -> Unit,
    onSaveLibrary: () -> Unit,
    onPrivacyDetails: () -> Unit,
    onTermsDetails: () -> Unit,
    onFindId: () -> Unit,
    onFindPassword: () -> Unit,
    canReturnToOnboarding: Boolean = false,
    onConfigureNotifications: () -> Unit = {},
    onConfigureAppLock: () -> Unit = {},
    onDisableNotifications: () -> Unit = {},
    onRetrySettings: () -> Unit = {},
    onNoticeChange: (Boolean) -> Unit = {},
) {
    val step = state.step
    val focusManager = LocalFocusManager.current
    val keyboardInsets = WindowInsets.ime
    val density = LocalDensity.current
    val keyboardVisible by remember(keyboardInsets, density) {
        derivedStateOf { keyboardInsets.getBottom(density) > 0 }
    }
    val authenticating = step == LoginFunnelStep.Authenticating
    val isLoginInput = authenticating || step == LoginFunnelStep.StudentId || step == LoginFunnelStep.Password
    val stepNumber = when (step) {
        LoginFunnelStep.StudentId -> 1
        LoginFunnelStep.Password, LoginFunnelStep.Authenticating -> 2
        LoginFunnelStep.Library -> 3
        LoginFunnelStep.Agreements -> 3
        LoginFunnelStep.AppLock -> 4
        LoginFunnelStep.Notifications -> 5
        LoginFunnelStep.Complete -> 3
    }
    val funnelCardColor = if (isSystemInDarkTheme()) Color(0xFF23252B) else Color(0xFFF6EFF1)
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
        .funnelGlow(blush = !isSystemInDarkTheme())
        .semantics { testTagsAsResourceId = true }.testTag("login_form")
        .windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
        val compact = isLoginInput && maxHeight < 480.dp
        val formScroll = rememberScrollState()
        LaunchedEffect(step) {
            if (step == LoginFunnelStep.StudentId || step == LoginFunnelStep.Password) formScroll.scrollTo(0)
        }
        Column(
            modifier = if (isLoginInput) Modifier.fillMaxWidth().verticalScroll(formScroll).heightIn(min = maxHeight) else Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = if (isLoginInput) 4.dp else 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if ((step == LoginFunnelStep.StudentId && canReturnToOnboarding) ||
                        step == LoginFunnelStep.Password || step == LoginFunnelStep.AppLock || step == LoginFunnelStep.Notifications) {
                        IconButton(onClick = onBack, modifier = Modifier.offset(x = (-12).dp).testTag("funnel_back")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "이전 단계", tint = MaterialTheme.colorScheme.onBackground)
                        }
                    } else {
                        Spacer(Modifier.height(48.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    if (step != LoginFunnelStep.Complete) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(3) { index ->
                            Box(Modifier.size(28.dp, 3.dp).background(
                                if (index < stepNumber) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                                CircleShape,
                            ))
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    if (step != LoginFunnelStep.Complete) {
                        Text(
                            text = "$stepNumber / 3",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Box(modifier = if (isLoginInput) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                val current = if (authenticating) LoginFunnelStep.Password else step
                Column(
                    modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()
                        .then(if (isLoginInput) Modifier else Modifier.fillMaxSize().verticalScroll(rememberScrollState()))
                        .padding(horizontal = 20.dp),
                    verticalArrangement = if (current == LoginFunnelStep.Complete) Arrangement.Center else Arrangement.Top,
                    horizontalAlignment = if (current == LoginFunnelStep.Complete) Alignment.CenterHorizontally else Alignment.Start,
                ) {
                    if (!isLoginInput && current != LoginFunnelStep.Complete && current != LoginFunnelStep.Agreements) {
                        Spacer(Modifier.height(28.dp))
                        FunnelIllustration(when (current) {
                            LoginFunnelStep.StudentId -> FunnelArtwork.Login
                            LoginFunnelStep.Password, LoginFunnelStep.Authenticating -> FunnelArtwork.Password
                            LoginFunnelStep.Library -> FunnelArtwork.Library
                            LoginFunnelStep.AppLock -> FunnelArtwork.Lock
                            LoginFunnelStep.Notifications -> FunnelArtwork.Notification
                            else -> FunnelArtwork.Agreement
                        }, modifier = if (isLoginInput) Modifier.height(48.dp) else Modifier, plain = true)
                    }
                    if (isLoginInput) Spacer(Modifier.height(24.dp))
                    when (current) {
                        LoginFunnelStep.StudentId -> {
                            val focusRequester = remember { FocusRequester() }
                            LaunchedEffect(Unit) { focusRequester.requestFocus() }
                            FunnelHeading(if (compact) "학번을 입력해 주세요" else "학번을\n입력해 주세요",
                                "KLAS에 로그인하기 위한 학번 10자리를 입력해주세요.", compact)
                            LoginInputViewport(keyboardVisible = keyboardVisible, error = null) {
                                OutlinedTextField(
                                    value = state.studentId,
                                    onValueChange = onStudentIdChange,
                                    shape = KlasControlShape,
                                    label = { Text("학번") },
                                    trailingIcon = {
                                        if (state.studentId.isNotEmpty()) {
                                            IconButton(onClick = { onStudentIdChange("") }) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(22.dp)
                                                        .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Close,
                                                        contentDescription = "학번 지우기",
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(13.dp),
                                                    )
                                                }
                                            }
                                        }
                                    },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester).testTag("login_student_id"),
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            RecoveryLink("학번이 생각나지 않나요?", onFindId)
                        }
                        LoginFunnelStep.Password -> {
                            val focusRequester = remember { FocusRequester() }
                            LaunchedEffect(Unit) { focusRequester.requestFocus() }
                            val spacing = if (compact) 6.dp else 12.dp
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(funnelCardColor, CircleShape)
                                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), CircleShape)
                                    .clickable(enabled = !authenticating, onClick = onBack)
                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Person,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = state.studentId,
                                    modifier = Modifier.alignByBaseline(),
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 15.sp,
                                        lineHeight = 18.sp,
                                        fontFeatureSettings = "tnum",
                                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                                        lineHeightStyle = LineHeightStyle(
                                            alignment = LineHeightStyle.Alignment.Center,
                                            trim = LineHeightStyle.Trim.Both,
                                        ),
                                    ),
                                    color = MaterialTheme.colorScheme.onBackground,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "변경",
                                    modifier = Modifier.alignByBaseline(),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontSize = 15.sp,
                                        lineHeight = 18.sp,
                                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                                        lineHeightStyle = LineHeightStyle(
                                            alignment = LineHeightStyle.Alignment.Center,
                                            trim = LineHeightStyle.Trim.Both,
                                        ),
                                    ),
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Spacer(Modifier.height(spacing))
                            Text(
                                text = if (compact) "KLAS 비밀번호를 입력해 주세요" else "KLAS 비밀번호를\n입력해 주세요",
                                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp, lineHeight = 28.sp),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Spacer(Modifier.height(spacing))
                            var revealed by remember { mutableStateOf(false) }
                            LaunchedEffect(authenticating) { if (authenticating) revealed = false }
                            val shake = remember { Animatable(0f) }
                            val haptic = LocalHapticFeedback.current
                            LaunchedEffect(state.error) {
                                if (state.error != null) {
                                    haptic.performHapticFeedback(HapticFeedbackType.Reject)
                                    for (x in listOf(-7f, 6f, -4f, 3f, 0f)) {
                                        shake.animateTo(x, androidx.compose.animation.core.tween(64))
                                    }
                                }
                            }
                            LoginInputViewport(keyboardVisible = keyboardVisible, error = state.error) {
                                OutlinedTextField(
                                    value = state.password,
                                    onValueChange = onPasswordChange,
                                    enabled = !authenticating,
                                    isError = state.error != null,
                                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                                        errorBorderColor = Color(0xFFFF453A),
                                        errorLabelColor = Color(0xFFFF453A),
                                        errorCursorColor = Color(0xFFFF453A),
                                    ),
                                    shape = KlasControlShape,
                                    label = { Text("비밀번호") },
                                    visualTransformation = if (revealed && !authenticating) VisualTransformation.None else PasswordVisualTransformation(),
                                    trailingIcon = {
                                        IconButton(
                                            onClick = { revealed = !revealed },
                                            enabled = !authenticating,
                                            modifier = Modifier.padding(end = 4.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (revealed) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                                contentDescription = if (revealed) "비밀번호 숨기기" else "비밀번호 표시",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().offset(x = shake.value.dp).focusRequester(focusRequester).testTag("login_password"),
                                )
                                state.error?.let {
                                    Text(
                                        it,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFFF453A),
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            RecoveryLink("비밀번호를 잊어버렸나요?", onFindPassword)
                        }
                        LoginFunnelStep.Authenticating -> Unit
                        LoginFunnelStep.Library -> {
                            val phoneFocusRequester = remember { FocusRequester() }
                            FunnelHeading("도서관 출입증도 설정해보세요.", "중앙도서관 출입증 정보를 설정해놓으면, 홈 화면 위젯에서 QR을 바로 열 수 있어요. 지금 건너뛰어도 다시 설정할 수 있어요.")
                            OutlinedTextField(state.studentId, {}, shape = KlasControlShape, label = { Text("학번") }, readOnly = true, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(12.dp))
                            OutlinedTextField(
                                state.libraryPassword, onLibraryPasswordChange,
                                shape = KlasControlShape,
                                label = { Text("중앙도서관 비밀번호") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(onNext = { phoneFocusRequester.requestFocus() }),
                                modifier = Modifier.fillMaxWidth().testTag("library_password"),
                            )
                            Spacer(Modifier.height(12.dp))
                            OutlinedTextField(
                                state.libraryPhone, onLibraryPhoneChange,
                                shape = KlasControlShape,
                                label = { Text("전화번호") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                                modifier = Modifier.fillMaxWidth().focusRequester(phoneFocusRequester).testTag("library_phone"),
                            )
                            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        }
                        LoginFunnelStep.Agreements -> {
                            FunnelHeading("거의 완료됐어요!", "더 안전하고 편리한 기능 사용을 위해 추가 설정이 필요해요. 지금 건너뛰어도 나중에 다시 설정할 수 있어요.")
                            SetupSwitchCard(
                                title = "앱 잠금",
                                detail = if (state.settingsReady && !state.canConfigureAppLock) {
                                    "잠금 설정은 앱 설정에서 변경할 수 있어요."
                                } else "비밀번호와 생체인증으로 앱을 보호해요.",
                                cardColor = funnelCardColor,
                                enabled = state.appLockEnabled,
                                interactive = state.canConfigureAppLock && !state.settingsBusy,
                                toggleTag = "onboarding_app_lock_toggle",
                            ) { if (it) onConfigureAppLock() }
                            Spacer(Modifier.height(12.dp))
                            SetupSwitchCard("곧 마감되는 할 일 알림", "마감이 얼마 남지 않은 할 일을 확인해 알림으로 알려드려요.", funnelCardColor, state.deadlineNotificationsEnabled, state.settingsReady && !state.settingsBusy) {
                                if (it) onConfigureNotifications() else onDisableNotifications()
                            }
                            if (!DemoSession.active) {
                                Spacer(Modifier.height(12.dp))
                                SetupSwitchCard(
                                    "공지사항 알림", NoticeCopy.onboarding, funnelCardColor,
                                    state.noticeNotificationsEnabled, !state.settingsBusy,
                                    toggleTag = "onboarding_notice_toggle", onChange = onNoticeChange,
                                )
                            }
                            if (state.settingsRefreshFailed) {
                                Text("추천 설정을 확인하지 못했어요.", color = MaterialTheme.colorScheme.error)
                                TextButton(onClick = onRetrySettings) { Text("다시 시도") }
                            }
                            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        }
                        LoginFunnelStep.AppLock -> {
                            FunnelHeading("보안을 강화해보세요.", "비밀번호와 생체인증으로 앱을 잠글 수 있어요. 앱 잠금을 설정하지 않으면 자동 로그인이 적용되어 별도 인증없이 앱을 실행하면 KLAS에 접근할 수 있어요. 건너뛰어도 나중에 설정에서 다시 잠글 수 있어요.")
                            if (state.appLockEnabled) Text("앱 잠금 설정 완료", color = MaterialTheme.colorScheme.primary)
                            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        }
                        LoginFunnelStep.Notifications -> {
                            FunnelHeading("곧 마감되는 할 일을 알려드릴까요?", "앱을 사용하지 않고 있을 때, 주기적으로 24시간 안에 마감되는 할 일이 있는지 확인해서 알림을 보내줄게요.")
                            DeadlineNotificationPreview()
                            if (state.deadlineNotificationsEnabled) Text("알림 설정 완료", color = MaterialTheme.colorScheme.primary)
                            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        }
                        LoginFunnelStep.Complete -> {
                            CompletionLoadingContent()
                            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
            if (isLoginInput) Spacer(Modifier.weight(1f))
            if (step != LoginFunnelStep.Complete) {
                Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = if (isLoginInput) 12.dp else 20.dp)) {
                    val enabled = when (step) {
                        LoginFunnelStep.Authenticating -> false
                        LoginFunnelStep.StudentId -> state.studentId.length == LoginFunnelStatus.STUDENT_ID_LENGTH
                        LoginFunnelStep.Password -> state.password.isNotEmpty()
                        LoginFunnelStep.Library -> state.libraryPassword.isNotBlank() && state.libraryPhone.isNotBlank()
                        LoginFunnelStep.Agreements -> !state.settingsBusy
                        else -> true
                    }
                    Button(
                        onClick = when (step) {
                            LoginFunnelStep.AppLock -> if (state.appLockEnabled) onContinue else onConfigureAppLock
                            LoginFunnelStep.Notifications -> if (state.deadlineNotificationsEnabled) onContinue else onConfigureNotifications
                            LoginFunnelStep.Library -> onSaveLibrary
                            LoginFunnelStep.Complete -> onContinue
                            else -> onContinue
                        },
                        enabled = enabled,
                        shape = CircleShape,
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.onBackground,
                            contentColor = MaterialTheme.colorScheme.background,
                            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("login_submit"),
                    ) {
                        if (authenticating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.size(8.dp))
                        }
                        Text(
                            text = when (step) {
                                LoginFunnelStep.StudentId -> "다음"
                                LoginFunnelStep.Password -> "로그인하기"
                                LoginFunnelStep.Library -> "출입증 저장하기"
                                LoginFunnelStep.Agreements -> "시작하기"
                                LoginFunnelStep.AppLock -> if (state.appLockEnabled) "계속" else "앱 잠금 설정하기"
                                LoginFunnelStep.Notifications -> if (state.deadlineNotificationsEnabled) "계속" else "알림 설정하기"
                                LoginFunnelStep.Complete -> "홈으로 가기"
                                LoginFunnelStep.Authenticating -> "KLAS 인증 중…"
                            },
                            fontSize = 17.sp,
                            lineHeight = 22.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    if (isLoginInput) {
                        Spacer(Modifier.height(12.dp))
                        LoginTermsFooter(
                            onTermsDetails = onTermsDetails,
                            onPrivacyDetails = onPrivacyDetails,
                        )
                        LoginSecurityInfo()
                    }
                    if (step == LoginFunnelStep.AppLock || step == LoginFunnelStep.Notifications) {
                        TextButton(onClick = onContinue, modifier = Modifier.fillMaxWidth().testTag(if (step == LoginFunnelStep.AppLock) "funnel_skip_app_lock" else "funnel_skip_notifications")) { Text("지금은 건너뛰기") }
                    }
                    if (step == LoginFunnelStep.Library) {
                        TextButton(
                            onClick = onSkipLibrary,
                            modifier = Modifier.fillMaxWidth().testTag("funnel_skip_library"),
                        ) { Text("지금은 건너뛰기", style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }
    }
}

@Composable
private fun FunnelHeading(title: String, description: String, compact: Boolean = false) {
    Text(title, style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 25.sp), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
    Spacer(Modifier.height(8.dp))
    Text(description, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(if (compact) 8.dp else 24.dp))
}

@Composable
private fun LoginInputViewport(keyboardVisible: Boolean, error: String?, content: @Composable () -> Unit) {
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(keyboardVisible) {
        if (keyboardVisible) {
            androidx.compose.runtime.withFrameNanos { }
            requester.bringIntoView()
        }
    }
    LaunchedEffect(error) {
        if (error != null) {
            androidx.compose.runtime.withFrameNanos { }
            requester.bringIntoView()
        }
    }
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(requester)) { content() }
}

@Composable
private fun CompletionCheck() {
    val scale = remember { Animatable(0.6f) }
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    suspend fun celebrate() {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        scale.snapTo(0.6f)
        scale.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 300f))
    }
    LaunchedEffect(Unit) { celebrate() }
    IconButton(onClick = { scope.launch { celebrate() } }, modifier = Modifier.size(96.dp)) {
        Icon(Icons.Default.CheckCircle, contentDescription = "완료 축하 애니메이션 다시 재생",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(80.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value })
    }
}

@Composable
private fun LoginTermsFooter(
    onTermsDetails: () -> Unit,
    onPrivacyDetails: () -> Unit,
) {
    val linkStyles = TextLinkStyles(
        style = SpanStyle(
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Medium,
            textDecoration = TextDecoration.Underline,
        ),
    )
    val text = buildAnnotatedString {
        append("로그인하면 ")
        withLink(LinkAnnotation.Clickable(tag = "terms", styles = linkStyles) { onTermsDetails() }) {
            append("이용약관")
        }
        append(" 및 ")
        withLink(LinkAnnotation.Clickable(tag = "privacy", styles = linkStyles) { onPrivacyDetails() }) {
            append("개인정보 처리방침")
        }
        append("에 동의하게 됩니다.")
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp, letterSpacing = 0.sp, textAlign = TextAlign.Center),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .testTag("login_terms_notice"),
    )
}

@Composable
private fun LoginSecurityInfo() {
    val context = androidx.compose.ui.platform.LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(KlasControlShape)
            .clickable {
                val uri = android.net.Uri.parse("https://klasplus.yuntae.in/security")
                runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, uri)) }
            }
            .padding(horizontal = 4.dp, vertical = 8.dp)
            .testTag("login_security_link"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.size(6.dp))
        Text(
            text = "로그인 정보는 학교 KLAS 서버로 직접 전달돼요.  ›",
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp, letterSpacing = 0.sp, textAlign = TextAlign.Center),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SetupSwitchCard(
    title: String,
    detail: String,
    cardColor: Color,
    enabled: Boolean,
    interactive: Boolean,
    toggleTag: String? = null,
    onChange: (Boolean) -> Unit,
) {
    SetupCard(title, detail, cardColor) {
        androidx.compose.material3.Switch(
            checked = enabled,
            modifier = if (toggleTag == null) Modifier else Modifier.testTag(toggleTag),
            enabled = interactive,
            onCheckedChange = onChange,
            colors = androidx.compose.material3.SwitchDefaults.colors(
                checkedTrackColor = Color(0xFFA22B3D),
            ),
        )
    }
}

@Composable
private fun SetupCard(
    title: String,
    detail: String,
    cardColor: Color,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .background(cardColor, KlasControlShape)
            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), KlasControlShape)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 20.sp), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing()
    }
}


@Composable
private fun RecoveryLink(title: String, onClick: () -> Unit) {
    val tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f)
    TextButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 8.dp),
        modifier = Modifier.height(40.dp),
    ) {
        Text(title, color = tint, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp))
        Spacer(Modifier.size(4.dp))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = tint, modifier = Modifier.size(18.dp))
    }
}


@Composable
internal fun CompletionLoadingContent() {
    CompletionCheck()
    Spacer(Modifier.height(24.dp))
    Text("모든 준비가 끝났어요", style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 25.sp), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
    Spacer(Modifier.height(8.dp))
    Text("홈 피드를 불러오고 있어요", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(16.dp))
    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
}
