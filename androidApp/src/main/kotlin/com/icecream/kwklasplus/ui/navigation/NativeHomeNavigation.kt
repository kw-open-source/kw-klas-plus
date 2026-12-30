package com.icecream.kwklasplus.ui.navigation

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Window
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

private data class HomeTab(val id: String, val label: String, val icon: ImageVector, val activeIcon: ImageVector)

private fun menuIcon(weight: Float) = ImageVector.Builder("Menu", 24.dp, 24.dp, 24f, 24f).apply {
    path(stroke = SolidColor(Color.Black), strokeLineWidth = weight, strokeLineCap = StrokeCap.Round) {
        for (y in listOf(6f, 12f, 18f)) {
            moveTo(4f, y)
            lineTo(20f, y)
        }
    }
}.build()

private val homeTabs = listOf(
    HomeTab("feed", "피드", Icons.Outlined.GridView, Icons.Rounded.Window),
    HomeTab("timetable", "일정", Icons.Outlined.CalendarMonth, Icons.Rounded.CalendarMonth),
    HomeTab("notice", "공지", Icons.Outlined.Campaign, Icons.Rounded.Campaign),
    HomeTab("menu", "전체", menuIcon(2f), menuIcon(3f)),
)

@Composable
fun NativeHomeNavigation(selectedTab: String, onSelect: (String) -> Unit) {
    val dark = isSystemInDarkTheme()
    val tint = if (dark) Color(0xFF202024) else Color.White
    val inactive = if (dark) Color(0xFFBCBCC2) else Color(0xFF757575)
    val selectedBackground = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.07f)
    val rim = Brush.verticalGradient(
        if (dark) listOf(Color.White.copy(alpha = 0.19f), Color.White.copy(alpha = 0.05f))
        else listOf(Color.White, Color(0x99DEDEE3)),
    )
    Box(
        modifier = Modifier
            .navigationBarsPadding()
            .padding(16.dp)
            .widthIn(max = 344.dp)
            .fillMaxWidth()
            .testTag("native_home_navigation")
            .dropShadow(CircleShape, Shadow(16.dp, Color.Black.copy(alpha = 0.09f), offset = DpOffset(0.dp, 3.dp)))
            .clip(CircleShape)
            .border(1.dp, rim, CircleShape)
            .background(tint.copy(alpha = 0.94f))
            .padding(4.dp),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(54.dp)) {
            val tabWidth = maxWidth / homeTabs.size
            val selectedIndex = homeTabs.indexOfFirst { it.id == selectedTab }.coerceAtLeast(0)
            val capsuleOffset by animateDpAsState(
                targetValue = tabWidth * selectedIndex,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 340f),
                label = "home_tab_capsule",
            )
            Box(
                Modifier
                    .offset(x = capsuleOffset)
                    .width(tabWidth)
                    .fillMaxHeight()
                    .background(selectedBackground, CircleShape),
            )
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                homeTabs.forEach { tab ->
                    val isSelected = selectedTab == tab.id
                    val contentColor = if (isSelected) MaterialTheme.colorScheme.primary else inactive
                    Column(
                        modifier = Modifier
                            .width(tabWidth)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .selectable(selected = isSelected, role = Role.Tab) { onSelect(tab.id) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.weight(1f), contentAlignment = Alignment.BottomCenter) {
                            Icon(
                                if (isSelected) tab.activeIcon else tab.icon,
                                contentDescription = null,
                                tint = contentColor,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        Text(
                            tab.label,
                            color = contentColor,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.padding(top = 2.dp, bottom = 6.dp),
                        )
                    }
                }
            }
        }
    }
}
