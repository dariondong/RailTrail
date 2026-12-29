package dev.dariondong.railtrail.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import dev.dariondong.railtrail.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private const val SPLASH_W = 1080f
private const val SPLASH_H = 1920f
private const val SPLASH_MS = 2700
private const val SPLASH_BG = 0xFF03171F
private const val SPLASH_ACCENT = 0xFF2CC8E6

private data class SplashStar(
    val x: Float,
    val y: Float,
    val k: Float,
    val alpha: Float,
    val width: Float,
    val length: Float,
)

private data class SplashData(val stars: List<SplashStar>) {
    companion object {
        fun create(): SplashData {
            var state = 97L
            fun rnd(): Float {
                state = (state * 1664525L + 1013904223L) and 0xFFFFFFFFL
                return (state / 4294967296.0).toFloat()
            }
            return SplashData(List(72) {
                SplashStar(
                    x = 30f + rnd() * 1020f,
                    y = rnd() * 2200f,
                    k = 0.65f + rnd() * 0.65f,
                    alpha = 0.16f + rnd() * 0.50f,
                    width = 1.0f + rnd() * 1.6f,
                    length = 18f + rnd() * 64f,
                )
            })
        }
    }
}

@Composable
fun RailTrailSplash(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val logo = remember { loadSplashLogo(context) }
    val data = remember { SplashData.create() }
    val progress = remember { Animatable(0f) }
    val titlePaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textAlign = AndroidPaint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 88f
            letterSpacing = 0.025f
            setShadowLayer(26f, 0f, 5f, 0xDD03171F.toInt())
        }
    }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(SPLASH_MS, easing = LinearEasing))
        onFinished()
    }
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(Color(SPLASH_BG)),
    ) {
        drawRailSplash(progress.value, data, logo, titlePaint)
    }
}

private fun loadSplashLogo(context: Context): ImageBitmap? {
    val drawable = ContextCompat.getDrawable(context, R.drawable.ic_logo) ?: return null
    val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    drawable.setBounds(0, 0, 512, 512)
    drawable.draw(canvas)
    return bitmap.asImageBitmap()
}

private fun DrawScope.drawRailSplash(
    rawT: Float,
    data: SplashData,
    logo: ImageBitmap?,
    titlePaint: AndroidPaint,
) {
    val t = rawT.coerceIn(0f, 1f)
    val viewScale = max(size.width / SPLASH_W, size.height / SPLASH_H)
    val offsetX = (size.width - SPLASH_W * viewScale) / 2f
    val offsetY = (size.height - SPLASH_H * viewScale) / 2f
    val appear = smooth(prog(t, 0.08f, 0.22f))
    val titleAlpha = smooth(prog(t, 0.56f, 0.28f))
    val starAlpha = smooth(prog(t, 0.02f, 0.20f)) * (1f - smooth(prog(t, 0.78f, 0.22f)))
    val trackAlpha = smooth(prog(t, 0.16f, 0.45f))
    val settleProgress = outCubic(prog(t, 0.18f, 0.74f))
    val logoY = 300f + 500f * settleProgress
    val logoScale = 0.64f + 0.36f * settleProgress
    val logoRotate = 9f * (1f - outCubic(prog(t, 0.18f, 0.72f)))
    val logoAlpha = smooth(prog(t, 0.10f, 0.18f))
    val glow = 0.5f + 0.5f * exp(-((t - 0.72f) / 0.22f).pow(2f))

    withTransform({
        translate(offsetX, offsetY)
        scale(viewScale, viewScale, pivot = Offset.Zero)
    }) {
        drawRect(Color(SPLASH_BG), size = Size(SPLASH_W, SPLASH_H))
        drawRect(
            brush = Brush.verticalGradient(
                listOf(Color(0xFF03131B), Color(0xFF062734), Color(0xFF0B3B4F)),
                startY = 0f,
                endY = SPLASH_H,
            ),
            size = Size(SPLASH_W, SPLASH_H),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(SPLASH_ACCENT).copy(alpha = 0.24f),
                    Color(0xFF0B3B4F).copy(alpha = 0.10f),
                    Color(SPLASH_BG).copy(alpha = 0f),
                ),
                center = Offset(540f, 900f),
                radius = 720f,
            ),
            radius = 720f,
            center = Offset(540f, 900f),
            alpha = appear * glow,
        )

        // Speed lines / stars moving backward as the train advances.
        data.stars.forEach { star ->
            val y = (((star.y - t * 1800f * star.k) % 2200f) + 2200f) % 2200f - 140f
            val len = star.length * (0.35f + 0.85f * t)
            drawLine(
                color = Color(0xFFC9F1FF),
                start = Offset(star.x, y),
                end = Offset(star.x, y - len),
                strokeWidth = star.width,
                cap = StrokeCap.Round,
                alpha = starAlpha * star.alpha,
            )
        }

        // Rails converge behind the train tile. They rise into view during the intro.
        if (trackAlpha > 0f) {
            val vanishY = 1150f
            val bottomY = 1920f
            val rise = (1f - trackAlpha) * 240f
            val railColor = Color(0xFF4DD7F2)
            val railDark = Color(0xFF1C687C)
            val leftTopX = 505f
            val rightTopX = 575f
            val leftBottomX = 170f
            val rightBottomX = 910f
            val railWidth = 7f
            drawLine(
                color = railColor.copy(alpha = 0.68f * trackAlpha),
                start = Offset(leftTopX, vanishY + rise),
                end = Offset(leftBottomX, bottomY),
                strokeWidth = railWidth,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = railColor.copy(alpha = 0.68f * trackAlpha),
                start = Offset(rightTopX, vanishY + rise),
                end = Offset(rightBottomX, bottomY),
                strokeWidth = railWidth,
                cap = StrokeCap.Round,
            )
            for (i in 0..13) {
                val u = i / 13f
                val eased = u * u
                val y = vanishY + rise + (bottomY - vanishY - rise) * eased
                val half = 34f + 370f * eased
                drawLine(
                    color = railDark.copy(alpha = 0.55f * trackAlpha),
                    start = Offset(540f - half, y),
                    end = Offset(540f + half, y),
                    strokeWidth = 3.5f + 3.5f * eased,
                    cap = StrokeCap.Round,
                )
            }
            drawLine(
                color = railColor.copy(alpha = 0.22f * trackAlpha),
                start = Offset(0f, vanishY + rise),
                end = Offset(SPLASH_W, vanishY + rise),
                strokeWidth = 2f,
            )
        }

        // Two soft headlight beams aimed down the rails.
        if (logoAlpha > 0f) {
            val beamAlpha = logoAlpha * (0.45f + 0.55f * settleProgress)
            val beam = Path().apply {
                moveTo(540f - 34f, logoY + 90f)
                lineTo(540f + 34f, logoY + 90f)
                lineTo(540f + 315f, 1920f)
                lineTo(540f - 315f, 1920f)
                close()
            }
            drawPath(
                path = beam,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFFFE7A0).copy(alpha = 0.20f * beamAlpha),
                        Color(SPLASH_ACCENT).copy(alpha = 0.08f * beamAlpha),
                        Color(SPLASH_ACCENT).copy(alpha = 0f),
                    ),
                    startY = logoY + 90f,
                    endY = 1920f,
                ),
            )
        }

        if (logo != null && logoAlpha > 0f) {
            withTransform({
                translate(540f, logoY)
                rotate(logoRotate, pivot = Offset.Zero)
                scale(logoScale, logoScale, pivot = Offset.Zero)
                translate(-256f, -256f)
            }) {
                drawImage(logo, topLeft = Offset.Zero, alpha = logoAlpha)
            }
        }

        if (titleAlpha > 0f) {
            val titleY = 1488f + (1f - titleAlpha) * 18f
            titlePaint.alpha = (titleAlpha * 255).toInt()
            drawContext.canvas.nativeCanvas.drawText("RailTrail", 540f, titleY, titlePaint)
            val lineAlpha = smooth(prog(t, 0.68f, 0.24f))
            if (lineAlpha > 0f) {
                drawLine(
                    color = Color(SPLASH_ACCENT).copy(alpha = 0.85f * lineAlpha),
                    start = Offset(462f, titleY + 28f),
                    end = Offset(618f, titleY + 28f),
                    strokeWidth = 3f,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

private fun prog(t: Float, start: Float, duration: Float): Float =
    ((t - start) / duration).coerceIn(0f, 1f)

private fun smooth(x: Float): Float {
    val v = x.coerceIn(0f, 1f)
    return v * v * (3f - 2f * v)
}

private fun outCubic(x: Float): Float {
    val v = x.coerceIn(0f, 1f)
    return 1f - (1f - v).pow(3f)
}
