package com.icecream.kwklasplus.feature.auth

import androidx.activity.compose.BackHandler
import android.animation.ValueAnimator
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.layout.Layout
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Constraints
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// MARK: - Onboarding

private data class OnboardingSlide(
    val id: Int,
    val badge: String,
    val title: String,
    val description: String,
    val glowX: Float,
    val glowY: Float,
    val lightGlow: Color,
    val darkGlow: Color,
)

private val onboardingSlides = listOf(
    OnboardingSlide(
        id = 0,
        badge = "피드",
        title = "지금 필요한 정보와\n남은 할 일을 한눈에",
        description = "내 시간표에 맞춰 필요한 정보를 띄워주고, 남은 할 일까지 한 눈에 확인해보세요.",
        glowX = 0.50f,
        glowY = 0.24f,
        lightGlow = Color(0xFFFF9FB3),
        darkGlow = Color(0xFFC43B5E),
    ),
    OnboardingSlide(
        id = 1,
        badge = "시간표",
        title = "한눈에 들어오는 나만의 시간표",
        description = "시간표를 명확한 건물명과 함께 보여줄게요. 홈 화면에 위젯으로 추가할 수도 있어요.",
        glowX = 0.28f,
        glowY = 0.28f,
        lightGlow = Color(0xFF5CC49A),
        darkGlow = Color(0xFF2F8F6E),
    ),
    OnboardingSlide(
        id = 2,
        badge = "캘린더",
        title = "캘린더로 한 번에 관리하는 일정",
        description = "학사 일정부터 과제 마감일, 개인 일정까지 캘린더로 놓치지 않고 관리하세요.",
        glowX = 0.72f,
        glowY = 0.26f,
        lightGlow = Color(0xFF56A8E8),
        darkGlow = Color(0xFF2F6EB5),
    ),
    OnboardingSlide(
        id = 3,
        badge = "전체 메뉴",
        title = "복잡한 메뉴를 검색과 즐겨찾기로",
        description = "새롭게 디자인된 성적 조회, 강의계획서 등 모든 KLAS 메뉴를 쉽게 찾아보세요.",
        glowX = 0.74f,
        glowY = 0.30f,
        lightGlow = Color(0xFFFFA8AF),
        darkGlow = Color(0xFF99284E),
    ),
    OnboardingSlide(
        id = 4,
        badge = "KLAS AI",
        title = "광운대를 가장 잘 아는 AI",
        description = "궁금한 점이 있다면 KLAS AI에게 물어보세요. 학교 공지와 내 강의 정보를 찾아 답변해줘요.",
        glowX = 0.50f,
        glowY = 0.22f,
        lightGlow = Color(0xFFB86BC9),
        darkGlow = Color(0xFF7A2F87),
    ),
)

@Composable
internal fun OnboardingContent(
    onStartClick: () -> Unit,
    autoAdvance: Boolean,
) {
    val isDark = isSystemInDarkTheme()
    val ink = MaterialTheme.colorScheme.onBackground
    val badgeColor = if (isDark) Color(0xFFF7A6B9) else Color(0xFF9B2140)
    val pagerState = rememberPagerState(pageCount = { onboardingSlides.size })
    val scope = rememberCoroutineScope()
    val motionEnabled = ValueAnimator.areAnimatorsEnabled()
    suspend fun moveToPage(page: Int) {
        if (motionEnabled) pagerState.animateScrollToPage(page) else pagerState.scrollToPage(page)
    }

    val currentSlide = onboardingSlides[pagerState.currentPage]
    val animatedGlowColor by animateColorAsState(
        targetValue = if (isDark) currentSlide.darkGlow else currentSlide.lightGlow,
        animationSpec = tween(durationMillis = 550),
        label = "onboarding_glow_color",
    )
    val animatedGlowX by animateFloatAsState(
        targetValue = currentSlide.glowX,
        animationSpec = tween(durationMillis = 550),
        label = "onboarding_glow_x",
    )
    val animatedGlowY by animateFloatAsState(
        targetValue = currentSlide.glowY,
        animationSpec = tween(durationMillis = 550),
        label = "onboarding_glow_y",
    )

    LaunchedEffect(pagerState.settledPage, autoAdvance, motionEnabled) {
        val page = pagerState.settledPage
        if (autoAdvance && motionEnabled && page < onboardingSlides.lastIndex) {
            delay(5_000)
            pagerState.animateScrollToPage(page + 1)
        }
    }

    BackHandler(enabled = pagerState.currentPage > 0) {
        scope.launch {
            moveToPage(pagerState.currentPage - 1)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .drawBehind {
                val fadeHeight = minOf(size.height * 0.45f, 360.dp.toPx())
                val background = if (isDark) {
                    Brush.verticalGradient(listOf(Color(0xFF521728), Color(0x00521728)), endY = fadeHeight)
                } else {
                    Brush.verticalGradient(listOf(Color(0xFFFFF8F9), Color(0xFFF7DCE2), Color(0xFFE2A9B8)))
                }
                drawRect(background)
                val center = Offset(size.width * animatedGlowX, fadeHeight * animatedGlowY)
                val radius = if (isDark) fadeHeight * 0.7f else minOf(fadeHeight * 0.7f, 235.dp.toPx())
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            animatedGlowColor.copy(alpha = if (isDark) 0.34f else 0.20f),
                            Color.Transparent,
                        ),
                        center = center,
                        radius = radius,
                    ),
                )
            }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .semantics { testTagsAsResourceId = true }
            .testTag("login_onboarding"),
    ) {
        val horizontalPadding = if (maxWidth >= 840.dp) 32.dp else 16.dp
        val copyInset = if (maxWidth >= 840.dp) 16.dp else 8.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = if (maxHeight < 540.dp) 8.dp else 24.dp),
            verticalArrangement = Arrangement.spacedBy(if (maxHeight < 540.dp) 10.dp else 20.dp),
        ) {
            // Full-bleed HorizontalPager (스와이프 시 좌우 잘림 방지)
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("onboarding_pager"),
            ) { page ->
                val slide = onboardingSlides[page]
                val isActive = pagerState.currentPage == page

                val copyModifier = Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = copyInset)
                Layout(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = horizontalPadding),
                    content = {
                        Box(Modifier.widthIn(max = 356.dp).fillMaxWidth()) {
                            OnboardingVisualStage(slide.id, isActive, isDark, ink)
                        }
                        Box(copyModifier) {
                            Text(
                                text = slide.badge,
                                color = badgeColor,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = compactStyle(lineHeight = 15.sp),
                                modifier = Modifier
                                    .background(
                                        badgeColor.copy(alpha = if (isDark) 0.16f else 0.12f),
                                        CircleShape,
                                    )
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                        Text(
                            modifier = copyModifier,
                            text = slide.title,
                            color = ink,
                            fontSize = 22.sp,
                            letterSpacing = (-0.5).sp,
                            fontWeight = FontWeight.Bold,
                            style = compactStyle(lineHeight = 28.sp),
                        )
                        Text(
                            modifier = copyModifier,
                            text = slide.description,
                            color = ink.copy(alpha = 0.78f),
                            fontSize = 15.sp,
                            style = compactStyle(lineHeight = 21.sp),
                        )
                    },
                ) { children, bounds ->
                    val natural = Constraints(maxWidth = bounds.maxWidth)
                    val (preview, badge, title, description) = children.map { it.measure(natural) }
                    val gap = 10.dp.roundToPx()
                    val textHeight = title.height + gap + description.height
                    val copyHeight = textHeight + gap + badge.height
                    val height = maxOf(bounds.minHeight, copyHeight)
                    val room = height - copyHeight - 2 * gap
                    layout(bounds.maxWidth, height) {
                        if (room >= 72.dp.roundToPx() && preview.height > 0) {
                            val scale = minOf(1f, room.toFloat() / preview.height)
                            preview.placeWithLayer((bounds.maxWidth - preview.width) / 2, (room - preview.height) / 2 + gap) {
                                scaleX = scale
                                scaleY = scale
                            }
                        }
                        val x = (bounds.maxWidth - title.width) / 2
                        val y = height - textHeight
                        badge.place(x, height - copyHeight)
                        title.place(x, y)
                        description.place(x, y + title.height + gap)
                    }
                }
            }

            // 하단 인디케이터 + CTA + 비공식 고지
            Column(
                modifier = Modifier
                    .padding(horizontal = horizontalPadding)
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .align(Alignment.CenterHorizontally)
                    .padding(horizontal = copyInset),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.semantics {
                        contentDescription = "${pagerState.currentPage + 1}/${onboardingSlides.size} 페이지"
                    },
                ) {
                    repeat(onboardingSlides.size) { index ->
                        val selected = index == pagerState.currentPage
                        val pillWidth by animateDpAsState(
                            targetValue = if (selected) 24.dp else 8.dp,
                            animationSpec = spring(
                                dampingRatio = 0.82f,
                                stiffness = Spring.StiffnessMediumLow,
                            ),
                            label = "onboarding_indicator_width",
                        )
                        Box(
                            modifier = Modifier
                                .size(width = pillWidth, height = 8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (selected) ink else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                                )
                                .clickable {
                                    scope.launch {
                                        moveToPage(index)
                                    }
                                },
                        )
                    }
                }

                Button(
                    onClick = onStartClick,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ink,
                        contentColor = MaterialTheme.colorScheme.background,
                    ),
                    elevation = ButtonDefaults.buttonElevation(
                        defaultElevation = if (isDark) 6.dp else 3.dp,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .testTag("login_start"),
                ) {
                    Text(
                        text = "KLAS 계정으로 시작하기",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = ink.copy(alpha = 0.62f),
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = "공식 앱이 아닌 개인이 개발한 비공식 앱입니다.",
                        color = ink.copy(alpha = 0.62f),
                        fontSize = 11.sp,
                        style = compactStyle(lineHeight = 14.sp),
                    )
                }
            }
        }
    }
}

// MARK: - Slide Visual Stages

@Composable
private fun OnboardingVisualStage(
    index: Int,
    isActive: Boolean,
    isDark: Boolean,
    ink: Color,
) {
    when (index) {
        0 -> FeedShowcaseStage(isActive = isActive, isDark = isDark, ink = ink)
        1 -> TimetableShowcaseStage(isActive = isActive, isDark = isDark, ink = ink)
        2 -> CalendarShowcaseStage(isActive = isActive, isDark = isDark, ink = ink)
        3 -> AllMenuShowcaseStage(isActive = isActive, isDark = isDark, ink = ink)
        else -> AIShowcaseStage(isActive = isActive, isDark = isDark, ink = ink)
    }
}

@Composable
private fun rememberStageMotion(isActive: Boolean): StageMotion {
    val springSpecFloat = spring<Float>(dampingRatio = 0.84f, stiffness = Spring.StiffnessLow)
    val springSpecDp = spring<Dp>(dampingRatio = 0.84f, stiffness = Spring.StiffnessLow)

    val topOffsetY by animateDpAsState(if (isActive) 0.dp else (-10).dp, springSpecDp, label = "top_y")
    val bottomOffsetY by animateDpAsState(if (isActive) 0.dp else 10.dp, springSpecDp, label = "bot_y")
    val mainScale by animateFloatAsState(if (isActive) 1f else 0.96f, springSpecFloat, label = "scale")
    val sideAlpha by animateFloatAsState(if (isActive) 1f else 0.45f, springSpecFloat, label = "alpha")

    return StageMotion(topOffsetY, bottomOffsetY, mainScale, sideAlpha)
}

private data class StageMotion(
    val topOffsetY: Dp,
    val bottomOffsetY: Dp,
    val mainScale: Float,
    val sideAlpha: Float,
)

/** 1번 슬라이드: 피드 (진행 중 수업 + 과목별 D-Day 마감 + 강의 알림) */
@Composable
private fun FeedShowcaseStage(
    isActive: Boolean,
    isDark: Boolean,
    ink: Color,
) {
    val motion = rememberStageMotion(isActive)
    val dDayRed = if (isDark) Color(0xFFFF6B85) else Color(0xFFC92A47)
    val dDayAmber = if (isDark) Color(0xFFFFB84D) else Color(0xFFB86A0E)
    val dDayGreen = if (isDark) Color(0xFF5AD67A) else Color(0xFF1F803A)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = motion.topOffsetY)
                .alpha(motion.sideAlpha)
                .introGlass(isDark = isDark, radius = 20.dp, elevated = true)
                .padding(16.dp)
                .testTag("onboarding_image"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = ink.copy(alpha = 0.76f), fontWeight = FontWeight.Normal)) {
                            append("지금은 ")
                        }
                        withStyle(SpanStyle(color = ink, fontWeight = FontWeight.Bold)) {
                            append("대학글쓰기")
                        }
                        withStyle(SpanStyle(color = ink.copy(alpha = 0.76f), fontWeight = FontWeight.Normal)) {
                            append(" 수업 중")
                        }
                    },
                    fontSize = 18.sp,
                    letterSpacing = (-0.3).sp,
                    style = compactStyle(lineHeight = 23.sp),
                )
                Text(
                    text = "11:45에 종료 · 한울관 204호",
                    fontSize = 12.sp,
                    color = ink.copy(alpha = 0.64f),
                    style = compactStyle(lineHeight = 16.sp, tabularNums = true),
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KlasSoftActionPill(title = "강의 홈", icon = null, prominent = true, isDark = isDark, ink = ink)
                KlasSoftActionPill(
                    title = "QR 출석",
                    icon = Icons.Outlined.QrCode2,
                    prominent = false,
                    isDark = isDark,
                    ink = ink,
                )
            }
        }

        // 2. 과목별 D-Day 마감 카드
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .scale(motion.mainScale)
                .introGlass(isDark = isDark, radius = 20.dp, elevated = true)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "광운인되기",
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = ink,
                    style = compactStyle(lineHeight = 19.sp),
                )
                Text(
                    text = "강의 홈",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ink.copy(alpha = 0.76f),
                    style = compactStyle(lineHeight = 13.sp),
                    modifier = Modifier
                        .background(ink.copy(alpha = 0.08f), CircleShape)
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                FeedDeadlineRow(dday = "D-6", color = dDayGreen, text = "온라인 강의 총 1개", ink = ink)
                FeedDeadlineRow(dday = "D-2", color = dDayAmber, text = "과제 총 1개", ink = ink)
                FeedDeadlineRow(dday = "D-DAY", color = dDayRed, text = "팀 프로젝트 총 1개", ink = ink)
            }
        }

        // 3. 강의 알림 카드
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = motion.bottomOffsetY)
                .alpha(motion.sideAlpha)
                .introGlass(isDark = isDark, radius = 15.dp, elevated = false)
                .padding(horizontal = 13.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .background(dDayRed.copy(alpha = 0.14f), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Notifications,
                    contentDescription = null,
                    tint = dDayRed,
                    modifier = Modifier.size(16.dp),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "대학영어 · 과제 제출 마감이 연장되었습니다",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = compactStyle(lineHeight = 16.sp),
                )
                Text(
                    text = "강의 알림 · 오늘 14:20",
                    fontSize = 10.5.sp,
                    color = ink.copy(alpha = 0.62f),
                    style = compactStyle(lineHeight = 14.sp, tabularNums = true),
                )
            }
        }
    }
}

/** 2번 슬라이드: 시간표 (보편적 교양 과목 + 온라인 수업 1개) */
private data class TimetableBlock(
    val day: Int,
    val row: Float,
    val span: Float,
    val title: String,
    val room: String,
    val lightColor: Color,
    val darkColor: Color,
)

private val timetableBlocks = listOf(
    TimetableBlock(0, 0.2f, 1.5f, "대학글쓰기", "한울204", Color(0xFFE7D58A), Color(0xFF9C8430)),
    TimetableBlock(0, 2.3f, 1.5f, "융합적사고", "동해102", Color(0xFFE29285), Color(0xFFA84C42)),
    TimetableBlock(0, 4.0f, 1.4f, "대학영어", "기념201", Color(0xFF8FDCE0), Color(0xFF2F8590)),

    TimetableBlock(1, 1.1f, 1.6f, "현대사회와윤리", "한울305", Color(0xFF8FE3A8), Color(0xFF2E8C53)),
    TimetableBlock(1, 2.9f, 2.2f, "심리학의이해", "기념304", Color(0xFFBEE37D), Color(0xFF678C2E)),

    TimetableBlock(2, 1.1f, 1.5f, "대학글쓰기", "한울204", Color(0xFFE7D58A), Color(0xFF9C8430)),
    TimetableBlock(2, 2.8f, 1.3f, "대학영어", "기념201", Color(0xFF8FDCE0), Color(0xFF2F8590)),
    TimetableBlock(2, 4.2f, 1.2f, "융합적사고", "동해102", Color(0xFFE29285), Color(0xFFA84C42)),

    TimetableBlock(3, 0.0f, 1.5f, "현대사회와윤리", "한울305", Color(0xFF8FE3A8), Color(0xFF2E8C53)),
    TimetableBlock(3, 1.6f, 1.5f, "세계문화의이해", "동해204", Color(0xFFC491EA), Color(0xFF7A47A6)),
    TimetableBlock(3, 3.7f, 1.7f, "심리학의이해", "기념304", Color(0xFFBEE37D), Color(0xFF678C2E)),

    TimetableBlock(4, 0.9f, 1.7f, "경제학입문", "누리201", Color(0xFF8DB8F2), Color(0xFF3B69AD)),
)

@Composable
private fun TimetableShowcaseStage(
    isActive: Boolean,
    isDark: Boolean,
    ink: Color,
) {
    val motion = rememberStageMotion(isActive)
    val days = listOf("월", "화", "수", "목", "금")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .scale(motion.mainScale)
                .introGlass(isDark = isDark, radius = 20.dp, elevated = true)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = "2026년도 2학기",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = ink,
                        style = compactStyle(lineHeight = 18.sp),
                    )
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = ink.copy(alpha = 0.64f),
                        modifier = Modifier.size(14.dp),
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Visibility,
                        contentDescription = null,
                        tint = ink.copy(alpha = 0.62f),
                        modifier = Modifier.size(14.dp),
                    )
                    Icon(
                        imageVector = Icons.Outlined.MoreHoriz,
                        contentDescription = null,
                        tint = ink.copy(alpha = 0.62f),
                        modifier = Modifier.size(14.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                days.forEach { day ->
                    Text(
                        text = day,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ink.copy(alpha = 0.66f),
                        textAlign = TextAlign.Center,
                        style = compactStyle(lineHeight = 13.sp),
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(204.dp),
            ) {
                val colGap = 4.dp
                val colWidth = (maxWidth - colGap * 4) / 5
                val slotHeight = maxHeight / 5.5f

                // 은은한 시간 그리드 선
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    repeat(5) {
                        HorizontalDivider(color = ink.copy(alpha = 0.08f))
                    }
                    Spacer(Modifier.height(1.dp))
                }

                // 강의 블록
                timetableBlocks.forEach { block ->
                    val blockBg = (if (isDark) block.darkColor else block.lightColor)
                        .copy(alpha = if (isDark) 0.76f else 0.94f)
                    val blockInk = if (isDark) Color.White else Color(0xFF1F1F24)
                    val blockHeight = (slotHeight * block.span - 3.dp).coerceAtLeast(28.dp)
                    val shape = RoundedCornerShape(7.dp)

                    Column(
                        modifier = Modifier
                            .offset(
                                x = (colWidth + colGap) * block.day,
                                y = slotHeight * block.row + if (isActive) 0.dp else 6.dp,
                            )
                            .width(colWidth)
                            .height(blockHeight)
                            .alpha(motion.sideAlpha)
                            .background(blockBg, shape)
                            .border(
                                width = 0.6.dp,
                                color = Color.White.copy(alpha = if (isDark) 0.16f else 0.45f),
                                shape = shape,
                            )
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(1.5.dp),
                    ) {
                        Text(
                            text = block.title,
                            fontSize = 9.sp,
                            letterSpacing = (-0.2).sp,
                            fontWeight = FontWeight.Bold,
                            color = blockInk,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = compactStyle(lineHeight = 11.sp),
                        )
                        Text(
                            text = block.room,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Medium,
                            color = blockInk.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = compactStyle(lineHeight = 10.sp),
                        )
                    }
                }
            }
        }

        // 별도 분리되는 온라인 수업 (1개 한정)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = motion.bottomOffsetY)
                .alpha(motion.sideAlpha)
                .introGlass(isDark = isDark, radius = 13.dp, elevated = false)
                .padding(horizontal = 13.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "광운인되기",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = compactStyle(lineHeight = 16.sp),
            )
            Text(
                text = "온라인",
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                color = ink.copy(alpha = 0.66f),
                style = compactStyle(lineHeight = 13.sp),
                modifier = Modifier
                    .background(ink.copy(alpha = 0.08f), CircleShape)
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            )
        }
    }
}

/** 3번 슬라이드: 캘린더 (보편적 학사·교양 일정 데이터) */
@Composable
private fun CalendarShowcaseStage(
    isActive: Boolean,
    isDark: Boolean,
    ink: Color,
) {
    val motion = rememberStageMotion(isActive)
    val weekdays = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    val assignmentCyan = if (isDark) Color(0xFF2EC9E6) else Color(0xFF0990AB)
    val assignmentBlue = if (isDark) Color(0xFF62A0FF) else Color(0xFF2467CC)
    val urgentCoral = if (isDark) Color(0xFFFF6B85) else Color(0xFFC92A47)
    val academicBarBg = if (isDark) Color(0xFF3A3A44) else Color(0xFF222228)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = motion.topOffsetY)
                .alpha(motion.sideAlpha)
                .introGlass(isDark = isDark, radius = 20.dp, elevated = true)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "10월",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = ink,
                    style = compactStyle(lineHeight = 20.sp),
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "오늘",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ink.copy(alpha = 0.78f),
                    style = compactStyle(lineHeight = 13.sp),
                    modifier = Modifier
                        .background(ink.copy(alpha = 0.08f), CircleShape)
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                )
                Spacer(Modifier.width(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = null,
                        tint = ink.copy(alpha = 0.64f),
                        modifier = Modifier.size(12.dp),
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = ink.copy(alpha = 0.64f),
                        modifier = Modifier.size(12.dp),
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                weekdays.forEach { day ->
                    Text(
                        text = day,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = ink.copy(alpha = 0.58f),
                        textAlign = TextAlign.Center,
                        style = compactStyle(lineHeight = 12.sp),
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // 13~19주
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CalendarDayNumberRow(
                        days = listOf(13, 14, 15, 16, 17, 18, 19),
                        selectedDay = null,
                        isDark = isDark,
                        ink = ink,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(CalendarColGap),
                    ) {
                        Spacer(Modifier.weight(1f))
                        CalendarMiniPill(text = "과제", color = assignmentBlue, modifier = Modifier.weight(1f))
                        CalendarMiniPill(text = "퀴즈", color = assignmentCyan, modifier = Modifier.weight(1f))
                        Spacer(Modifier.weight(1f))
                        Spacer(Modifier.weight(1f))
                        CalendarMiniPill(text = "강의", color = assignmentCyan, modifier = Modifier.weight(1f))
                        Spacer(Modifier.weight(1f))
                    }
                }

                // 20~26주
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CalendarDayNumberRow(
                        days = listOf(20, 21, 22, 23, 24, 25, 26),
                        selectedDay = 24,
                        isDark = isDark,
                        ink = ink,
                    )
                    CalendarSpanBar(
                        startCol = 1,
                        spanCols = 5,
                        text = "2학기 중간고사 기간",
                        color = academicBarBg,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(CalendarColGap),
                    ) {
                        Spacer(Modifier.weight(1f))
                        CalendarMiniPill(text = "발표", color = urgentCoral, modifier = Modifier.weight(1f))
                        CalendarOverflowTag("+2", ink, Modifier.weight(1f))
                        CalendarOverflowTag("+3", ink, Modifier.weight(1f))
                        CalendarOverflowTag("+3", ink, Modifier.weight(1f))
                        CalendarOverflowTag("+2", ink, Modifier.weight(1f))
                        Spacer(Modifier.weight(1f))
                    }
                }

                // 27~31주
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CalendarDayNumberRow(
                        days = listOf(27, 28, 29, 30, 31, null, null),
                        selectedDay = null,
                        isDark = isDark,
                        ink = ink,
                    )
                    CalendarSpanBar(
                        startCol = 0,
                        spanCols = 5,
                        text = "2학기 강의 중간 평가",
                        color = academicBarBg,
                    )
                }
            }
        }

        // 선택 날짜 상세 일정 카드
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .scale(motion.mainScale)
                .offset(y = motion.bottomOffsetY)
                .introGlass(isDark = isDark, radius = 20.dp, elevated = true)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "10월 24일, 목요일",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = ink,
                    style = compactStyle(lineHeight = 18.sp),
                )
                Text(
                    text = "일정 3건",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = assignmentBlue,
                    style = compactStyle(lineHeight = 14.sp, tabularNums = true),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CalendarEventRow(
                    dotColor = assignmentBlue,
                    title = "[과제] 대학글쓰기 :: 에세이 초안 제출",
                    time = "00:00 - 23:59",
                    ink = ink,
                )
                CalendarEventRow(
                    dotColor = if (isDark) Color.White.copy(alpha = 0.75f) else Color(0xFF242429),
                    title = "2학기 중간고사 기간",
                    time = "00:00 - 23:59",
                    ink = ink,
                )
                CalendarEventRow(
                    dotColor = urgentCoral,
                    title = "교내 장학금 신청 마감",
                    time = "00:00 - 23:59",
                    ink = ink,
                )
            }
        }
    }
}

/** 4번 슬라이드: 전체 탭 (프로필·평점·모바일 학생증 + 메뉴 검색 + 즐겨찾기 / 수강관리 분리) */
@Composable
private fun AllMenuShowcaseStage(
    isActive: Boolean,
    isDark: Boolean,
    ink: Color,
) {
    val motion = rememberStageMotion(isActive)
    val starCoral = if (isDark) Color(0xFFFF7A91) else Color(0xFFC92A47)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        // 1. 프로필 & 모바일 학생증 요약 카드
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = motion.topOffsetY)
                .alpha(motion.sideAlpha)
                .introGlass(isDark = isDark, radius = 18.dp, elevated = false)
                .padding(horizontal = 15.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "김광운",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = ink,
                        style = compactStyle(lineHeight = 20.sp),
                    )
                    Text(
                        text = "모바일 학생증",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ink.copy(alpha = 0.80f),
                        style = compactStyle(lineHeight = 13.sp),
                        modifier = Modifier
                            .background(ink.copy(alpha = 0.08f), CircleShape)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                Text(
                    text = "광운대학교 · 2학년 재학",
                    fontSize = 11.sp,
                    color = ink.copy(alpha = 0.64f),
                    style = compactStyle(lineHeight = 14.sp),
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "취득학점",
                        fontSize = 10.sp,
                        color = ink.copy(alpha = 0.62f),
                        style = compactStyle(lineHeight = 13.sp),
                    )
                    Text(
                        text = "64",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = ink,
                        style = compactStyle(lineHeight = 20.sp, tabularNums = true),
                    )
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "평균평점",
                        fontSize = 10.sp,
                        color = ink.copy(alpha = 0.62f),
                        style = compactStyle(lineHeight = 13.sp),
                    )
                    Text(
                        text = "4.25",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = ink,
                        style = compactStyle(lineHeight = 20.sp, tabularNums = true),
                    )
                }
            }
        }

        // 2. 메뉴 검색바
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .introGlass(isDark = isDark, radius = 15.dp, elevated = true)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = starCoral,
                modifier = Modifier.size(17.dp),
            )
            Text(
                text = "메뉴 검색",
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = ink.copy(alpha = 0.64f),
                style = compactStyle(lineHeight = 18.sp),
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "성적 · 강의계획서 · 학식",
                fontSize = 10.5.sp,
                color = ink.copy(alpha = 0.48f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = compactStyle(lineHeight = 14.sp),
            )
        }

        // 3. 즐겨찾기 / 수강관리 분리 리스트
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .scale(motion.mainScale)
                .offset(y = motion.bottomOffsetY)
                .introGlass(isDark = isDark, radius = 20.dp, elevated = true)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "즐겨찾기",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = ink.copy(alpha = 0.64f),
                style = compactStyle(lineHeight = 14.sp),
                modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 3.dp),
            )

            AllMenuRow(
                icon = Icons.Outlined.Search,
                iconTint = if (isDark) Color(0xFF9CA3AF) else Color(0xFF525866),
                title = "수강/성적 조회",
                isKlasPlus = true,
                starred = true,
                highlighted = true,
                isDark = isDark,
                ink = ink,
            )
            AllMenuRow(
                icon = Icons.Outlined.MenuBook,
                iconTint = if (isDark) Color(0xFF6CA6FF) else Color(0xFF2467CC),
                title = "강의계획서 조회",
                isKlasPlus = true,
                starred = true,
                highlighted = false,
                isDark = isDark,
                ink = ink,
            )

            HorizontalDivider(
                color = ink.copy(alpha = 0.06f),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            )

            Text(
                text = "수강관리",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = ink.copy(alpha = 0.64f),
                style = compactStyle(lineHeight = 14.sp),
                modifier = Modifier.padding(start = 8.dp, bottom = 3.dp),
            )

            AllMenuRow(
                icon = Icons.Outlined.CalendarToday,
                iconTint = if (isDark) Color(0xFFFF7A91) else Color(0xFFC92A47),
                title = "수업시간표",
                isKlasPlus = false,
                starred = false,
                highlighted = false,
                isDark = isDark,
                ink = ink,
            )
            AllMenuRow(
                icon = Icons.Outlined.CheckBox,
                iconTint = if (isDark) Color(0xFF5AD67A) else Color(0xFF1F803A),
                title = "출석관리",
                isKlasPlus = false,
                starred = false,
                highlighted = false,
                isDark = isDark,
                ink = ink,
            )
        }
    }
}

/** 5번 슬라이드: KLAS AI (질문·답변 전용 구성, 답변 카드 이모지 제거) */
@Composable
private fun AIShowcaseStage(
    isActive: Boolean,
    isDark: Boolean,
    ink: Color,
) {
    val motion = rememberStageMotion(isActive)
    val roseAccent = if (isDark) Color(0xFFFF6B8B) else Color(0xFFB02042)
    val roseAccentEnd = if (isDark) Color(0xFFA8325E) else Color(0xFF8C1D48)
    val violetAccent = if (isDark) Color(0xFFC28CFF) else Color(0xFF6D35AB)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. 사용자 질문 말풍선
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = motion.topOffsetY)
                .alpha(motion.sideAlpha),
            horizontalArrangement = Arrangement.End,
        ) {
            Text(
                text = "최근 학교 공지사항 핵심만 요약해줘",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White,
                style = compactStyle(lineHeight = 18.sp),
                modifier = Modifier
                    .shadow(
                        elevation = 6.dp,
                        shape = CircleShape,
                        ambientColor = roseAccent.copy(alpha = 0.24f),
                        spotColor = roseAccent.copy(alpha = 0.28f),
                    )
                    .background(
                        Brush.linearGradient(listOf(roseAccent, roseAccentEnd)),
                        CircleShape,
                    )
                    .padding(horizontal = 15.dp, vertical = 10.dp),
            )
        }

        // 2. KLAS AI 답변 카드 (이모지/심볼 제거)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .scale(motion.mainScale)
                .offset(y = motion.bottomOffsetY)
                .introGlass(isDark = isDark, radius = 22.dp, elevated = true)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "KLAS AI",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = ink,
                    style = compactStyle(lineHeight = 20.sp),
                )
                Text(
                    text = "공지 3건 요약",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = violetAccent,
                    style = compactStyle(lineHeight = 13.sp),
                    modifier = Modifier
                        .background(violetAccent.copy(alpha = 0.14f), CircleShape)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "방금 전",
                    fontSize = 10.5.sp,
                    color = ink.copy(alpha = 0.56f),
                    style = compactStyle(lineHeight = 14.sp),
                )
            }

            Text(
                text = "최근 게시된 학사 공지 중 마감일이 가까운 주요 안내 3건을 정리했어요.",
                fontSize = 12.sp,
                color = ink.copy(alpha = 0.76f),
                style = compactStyle(lineHeight = 18.sp),
            )

            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                NoticeSummaryRow("2학기 학생증 발급 및 수령 안내", "교육지원팀", "신규", true, isDark, ink)
                NoticeSummaryRow("중간고사 강의평가 참여 기간 안내", "학사공지", "D-3", true, isDark, ink)
                NoticeSummaryRow("교내 장학금 신청 일정 및 서류 안내", "학생복지팀", "접수중", false, isDark, ink)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("학사일정 보기", "공지 원문 보기").forEach { label ->
                    Text(
                        text = label,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ink.copy(alpha = 0.82f),
                        style = compactStyle(lineHeight = 14.sp),
                        modifier = Modifier
                            .background(ink.copy(alpha = 0.08f), CircleShape)
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

// MARK: - Onboarding Micro Components

private val CalendarColGap = 3.dp

private fun compactStyle(
    lineHeight: TextUnit = TextUnit.Unspecified,
    tabularNums: Boolean = false,
): TextStyle = TextStyle(
    lineHeight = lineHeight,
    fontFeatureSettings = if (tabularNums) "tnum" else null,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
)

@Composable
private fun KlasSoftActionPill(
    title: String,
    icon: ImageVector?,
    prominent: Boolean,
    isDark: Boolean,
    ink: Color,
) {
    val roseText = if (isDark) Color(0xFFFFA3B8) else Color(0xFF8F1D3A)
    val bgColor = if (prominent) {
        (if (isDark) Color(0xFFFF6B8B) else Color(0xFFF5B8C6)).copy(alpha = if (isDark) 0.22f else 0.42f)
    } else {
        ink.copy(alpha = if (isDark) 0.10f else 0.07f)
    }
    val fgColor = if (prominent) roseText else ink.copy(alpha = 0.86f)

    Row(
        modifier = Modifier
            .background(bgColor, CircleShape)
            .padding(horizontal = 13.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(13.dp),
            )
        }
        Text(
            text = title,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = fgColor,
            style = compactStyle(lineHeight = 15.sp),
        )
    }
}

@Composable
private fun FeedDeadlineRow(
    dday: String,
    color: Color,
    text: String,
    ink: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = dday,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.ExtraBold,
            color = color,
            style = compactStyle(lineHeight = 15.sp, tabularNums = true),
            modifier = Modifier.width(48.dp),
        )
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = ink.copy(alpha = 0.90f),
            style = compactStyle(lineHeight = 16.sp),
        )
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = ink.copy(alpha = 0.48f),
            modifier = Modifier.size(14.dp),
        )
    }
}

@Composable
private fun CalendarDayNumberRow(
    days: List<Int?>,
    selectedDay: Int?,
    isDark: Boolean,
    ink: Color,
) {
    val selectedBg = if (isDark) Color(0xFFFF6B85) else Color(0xFFB8294B)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(CalendarColGap),
    ) {
        days.forEach { day ->
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                if (day != null) {
                    val isSelected = day == selectedDay
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .then(
                                if (isSelected) Modifier.background(selectedBg, CircleShape) else Modifier,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = day.toString(),
                            fontSize = 10.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) Color.White else ink.copy(alpha = 0.84f),
                            style = compactStyle(lineHeight = 12.sp, tabularNums = true),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarSpanBar(
    startCol: Int,
    spanCols: Int,
    text: String,
    color: Color,
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(17.dp),
    ) {
        val colWidth = (maxWidth - CalendarColGap * 6) / 7
        Box(
            modifier = Modifier
                .offset(x = (colWidth + CalendarColGap) * startCol)
                .width(colWidth * spanCols + CalendarColGap * (spanCols - 1))
                .fillMaxHeight()
                .background(color, RoundedCornerShape(4.dp))
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = text,
                fontSize = 9.sp,
                letterSpacing = (-0.1).sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = compactStyle(lineHeight = 11.sp),
            )
        }
    }
}

@Composable
private fun CalendarMiniPill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(16.dp)
            .background(color, RoundedCornerShape(4.dp))
            .padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            style = compactStyle(lineHeight = 10.5.sp),
        )
    }
}

@Composable
private fun CalendarOverflowTag(
    text: String,
    ink: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.height(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 8.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = ink.copy(alpha = 0.62f),
            textAlign = TextAlign.Center,
            style = compactStyle(lineHeight = 10.5.sp, tabularNums = true),
        )
    }
}

@Composable
private fun CalendarEventRow(
    dotColor: Color,
    title: String,
    time: String,
    ink: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(dotColor, CircleShape),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = compactStyle(lineHeight = 16.sp),
            )
            Text(
                text = time,
                fontSize = 10.sp,
                color = ink.copy(alpha = 0.62f),
                style = compactStyle(lineHeight = 13.sp, tabularNums = true),
            )
        }
    }
}

@Composable
private fun AllMenuRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    isKlasPlus: Boolean,
    starred: Boolean,
    highlighted: Boolean,
    isDark: Boolean,
    ink: Color,
) {
    val roseBadge = if (isDark) Color(0xFFFF7A94) else Color(0xFFB02042)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (highlighted) {
                    Modifier.background(roseBadge.copy(alpha = 0.09f), RoundedCornerShape(11.dp))
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier.size(22.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(17.dp),
            )
        }
        Text(
            text = title,
            fontSize = 13.5.sp,
            fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = compactStyle(lineHeight = 18.sp),
        )
        if (isKlasPlus) {
            Text(
                text = "KLAS+",
                fontSize = 9.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = roseBadge,
                style = compactStyle(lineHeight = 12.sp),
                modifier = Modifier
                    .background(roseBadge.copy(alpha = 0.14f), CircleShape)
                    .padding(horizontal = 7.dp, vertical = 2.5.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        Icon(
            imageVector = if (starred) Icons.Filled.Star else Icons.Outlined.StarOutline,
            contentDescription = null,
            tint = if (starred) roseBadge else ink.copy(alpha = 0.36f),
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun NoticeSummaryRow(
    title: String,
    meta: String,
    tag: String,
    urgent: Boolean,
    isDark: Boolean,
    ink: Color,
) {
    val roseAccent = if (isDark) Color(0xFFFF6B8B) else Color(0xFFB02042)
    val tagFg = if (urgent) roseAccent else ink.copy(alpha = 0.72f)
    val tagBg = (if (urgent) roseAccent else ink).copy(alpha = 0.11f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ink.copy(alpha = 0.055f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = compactStyle(lineHeight = 16.sp),
            )
            Text(
                text = meta,
                fontSize = 10.sp,
                color = ink.copy(alpha = 0.62f),
                style = compactStyle(lineHeight = 13.sp),
            )
        }
        Text(
            text = tag,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            color = tagFg,
            style = compactStyle(lineHeight = 12.sp),
            modifier = Modifier
                .background(tagBg, CircleShape)
                .padding(horizontal = 7.dp, vertical = 3.dp),
        )
    }
}

// MARK: - Login Form Content

// MARK: - Glass Styling (Light/Dark + Top-lit Gradient Border)

private fun Modifier.introGlass(
    isDark: Boolean,
    radius: Dp = 16.dp,
    elevated: Boolean = true,
): Modifier {
    val shape = RoundedCornerShape(radius)
    val shadowModifier = if (!isDark) {
        Modifier.shadow(
            elevation = if (elevated) 6.dp else 2.dp,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = 0.08f),
            spotColor = Color.Black.copy(alpha = 0.10f),
            clip = false,
        )
    } else {
        Modifier
    }

    val baseFillModifier = if (isDark) {
        Modifier
            .background(
                Color(0xFF1A1014).copy(alpha = if (elevated) 0.58f else 0.42f),
                shape,
            )
            .background(
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = if (elevated) 0.11f else 0.06f),
                        Color.White.copy(alpha = 0.02f),
                    ),
                ),
                shape,
            )
    } else {
        Modifier.background(
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = if (elevated) 0.88f else 0.78f),
                    Color.White.copy(alpha = if (elevated) 0.74f else 0.64f),
                ),
            ),
            shape,
        )
    }

    val borderBrush = Brush.verticalGradient(
        if (isDark) {
            listOf(
                Color.White.copy(alpha = if (elevated) 0.24f else 0.14f),
                Color.White.copy(alpha = 0.05f),
            )
        } else {
            listOf(
                Color.White.copy(alpha = 0.95f),
                Color.Black.copy(alpha = 0.10f),
            )
        },
    )

    return this
        .then(shadowModifier)
        .then(baseFillModifier)
        .border(width = 1.dp, brush = borderBrush, shape = shape)
}