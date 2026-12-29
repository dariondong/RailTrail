package dev.dariondong.railtrail.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
fun RailTrailSplash(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress = remember { Animatable(0f) }
    val ui = remember { uiColors(RpTheme.DARK) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(1700, easing = FastOutSlowInEasing))
        delay(550)
        onFinished()
    }
    val reveal = smooth((progress.value / 0.62f).coerceIn(0f, 1f))
    val title = smooth(((progress.value - 0.38f) / 0.40f).coerceIn(0f, 1f))
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF03171F), Color(0xFF072833), Color(0xFF0B3B4F)),
                )
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .fillMaxWidth(0.92f)
                    .aspectRatio(3.2f)
                    .graphicsLayer { alpha = reveal }
            ) {
                Train3DArt('G', RpTheme.DARK, ui, Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(22.dp))
            Text(
                "RailTrail",
                color = Color(0xFFF4FBFE),
                fontSize = 36.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp,
                modifier = Modifier.graphicsLayer {
                    alpha = title
                    translationY = (1f - title) * 10f
                },
            )
        }
    }
}

private fun smooth(x: Float): Float = x * x * (3f - 2f * x)
