package com.icecream.kwklasplus.feature.startup

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.colorResource
import com.icecream.kwklasplus.R
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

@Composable
fun AuthenticationLoadingScreen(
    message: String,
    modifier: Modifier = Modifier,
    playEntrance: Boolean = true,
    onEntranceFinished: () -> Unit = {},
) {
    val isDark = isSystemInDarkTheme()
    val backgroundColor = if (isDark) Color(0xFF121214) else Color.White

    Surface(
        modifier = modifier.fillMaxSize(),
        color = backgroundColor,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("authentication_loading"),
            contentAlignment = Alignment.Center,
        ) {
            KlasAnimatedSplashLogo(
                playEntrance = playEntrance,
                onEntranceFinished = onEntranceFinished,
                modifier = Modifier
                    .size(96.dp)
                    .semantics { contentDescription = message },
            )
        }
    }
}

@Composable
private fun KlasAnimatedSplashLogo(
    playEntrance: Boolean,
    onEntranceFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val muted = colorResource(R.color.splash_muted)
    val mutedPlus = colorResource(R.color.splash_muted_plus)
    val burgundy = colorResource(R.color.splash_burgundy)
    val coral = colorResource(R.color.splash_coral)
    val motionEnabled = remember { ValueAnimator.areAnimatorsEnabled() }
    val animateEntrance = playEntrance && motionEnabled

    val kProgress = remember(animateEntrance) { Animatable(if (animateEntrance) 0f else 1f) }
    val plusProgress = remember(animateEntrance) { Animatable(if (animateEntrance) 0f else 1f) }
    val tipProgress = remember(animateEntrance) { Animatable(if (animateEntrance) 0f else 1f) }
    val finishEntrance = rememberUpdatedState(onEntranceFinished)
    LaunchedEffect(animateEntrance) {
        if (animateEntrance) {
            val easing = CubicBezierEasing(0.33f, 0f, 0.67f, 1f)
            coroutineScope {
                launch { kProgress.animateTo(1f, tween(440, easing = easing)) }
                launch { plusProgress.animateTo(1f, tween(380, delayMillis = 220, easing = easing)) }
                launch { tipProgress.animateTo(1f, tween(340, delayMillis = 420, easing = easing)) }
            }
            withFrameNanos { }
        }
        finishEntrance.value()
    }

    val kPath = remember { Path() }

    Canvas(modifier = modifier) {
        val unit = size.minDimension / 120f
        val kValue = kProgress.value
        val plusValue = plusProgress.value

        kPath.reset()
        kPath.moveTo(8.25f * unit, 14f * unit)
        kPath.lineTo(99.55f * unit, 14f * unit)
        kPath.lineTo(54f * unit, 60f * unit)
        kPath.lineTo(99.55f * unit, 106f * unit)
        kPath.lineTo(8.25f * unit, 106f * unit)
        kPath.close()

        drawPath(kPath, lerp(muted, burgundy, kValue))
        val plusColor = lerp(mutedPlus, burgundy, plusValue)
        val strokeWidth = 11f * unit
        drawLine(plusColor, Offset(87.5f, 46.5f) * unit, Offset(87.5f, 73.5f) * unit, strokeWidth, StrokeCap.Round)
        drawLine(plusColor, Offset(74f, 60f) * unit, Offset(87.5f, 60f) * unit, strokeWidth, StrokeCap.Round)
        drawLine(lerp(mutedPlus, coral, tipProgress.value), Offset(91f, 60f) * unit, Offset(101f, 60f) * unit, strokeWidth, StrokeCap.Round)
    }
}
