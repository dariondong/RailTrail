package dev.dariondong.railtrail.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.max

private const val T3_W = 900f
private const val T3_H = 280f

/** A shaded, perspective 3D-style high-speed train illustration drawn with Canvas. */
@Composable
fun Train3DArt(
    cls: Char,
    theme: RpTheme,
    ui: UiColors,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val scale = max(size.width / T3_W, size.height / T3_H)
        val ox = (size.width - T3_W * scale) / 2f
        val oy = (size.height - T3_H * scale) / 2f
        withTransform({
            translate(ox, oy)
            scale(scale, scale, pivot = Offset.Zero)
        }) {
            drawTrain3D(cls, theme, ui)
        }
    }
}

private fun DrawScope.drawTrain3D(cls: Char, theme: RpTheme, ui: UiColors) {
    val light = theme == RpTheme.LIGHT
    val classColor = Color(trainColor(cls, theme))
    val bodyTop = if (light) Color(0xFFF9FCFF) else Color(0xFFE9F1F7)
    val bodyMid = if (light) Color(0xFFDCE7F0) else Color(0xFFC5D3DE)
    val bodyLow = if (light) Color(0xFFAEBFCE) else Color(0xFF899AA9)
    val roof = if (light) Color(0xFFEFF5FA) else Color(0xFFF4F8FB)
    val rearTop = if (light) Color(0xFFE7EFF6) else Color(0xFFD4DFE8)
    val rearLow = if (light) Color(0xFFB5C5D2) else Color(0xFF98A8B7)
    val glass = Color(0xFF0A1B26)
    val glassGlow = Color(0xFF2B7594)
    val shadowColor = if (light) Color.Black.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.38f)
    val railColor = ui.muted.copy(alpha = if (light) 0.38f else 0.52f)
    val outline = ui.text.copy(alpha = if (light) 0.12f else 0.25f)

    // Rails and a soft cast shadow.
    drawOval(shadowColor, Offset(150f, 232f), Size(690f, 32f))
    drawLine(railColor, Offset(20f, 250f), Offset(880f, 232f), strokeWidth = 4f, cap = StrokeCap.Round)
    drawLine(railColor.copy(alpha = 0.7f), Offset(20f, 264f), Offset(880f, 246f), strokeWidth = 3f, cap = StrokeCap.Round)
    for (i in 0..19) {
        val x = 30f + i * 44f
        val y1 = 252f - i * 1.05f
        val y2 = 267f - i * 1.05f
        drawLine(railColor.copy(alpha = 0.32f), Offset(x, y1), Offset(x - 12f, y2), strokeWidth = 2.2f, cap = StrokeCap.Round)
    }

    // The second car is behind the nose car and slightly smaller, which gives depth.
    val rearBody = Path().apply {
        moveTo(535f, 201f)
        lineTo(535f, 122f)
        cubicTo(545f, 107f, 565f, 100f, 590f, 100f)
        lineTo(878f, 91f)
        cubicTo(889f, 90f, 896f, 95f, 896f, 105f)
        lineTo(896f, 186f)
        cubicTo(896f, 194f, 890f, 198f, 881f, 199f)
        close()
    }
    drawPath(
        path = rearBody,
        brush = Brush.verticalGradient(
            colors = listOf(rearTop, bodyMid, rearLow),
            startY = 100f,
            endY = 201f,
        ),
    )
    drawPath(rearBody, outline, style = Stroke(1.5f, join = StrokeJoin.Round))
    clipPath(rearBody) {
        drawRoundRect(
            color = Color(0xFF09202C),
            topLeft = Offset(610f, 123f),
            size = Size(288f, 26f),
            cornerRadius = CornerRadius(7f, 7f),
        )
        for (i in 0..4) {
            val x = 634f + i * 54f
            drawRoundRect(
                color = glass,
                topLeft = Offset(x, 126f),
                size = Size(42f, 18f),
                cornerRadius = CornerRadius(4f, 4f),
            )
            drawRoundRect(
                color = glassGlow.copy(alpha = 0.55f),
                topLeft = Offset(x + 4f, 127f),
                size = Size(30f, 4f),
                cornerRadius = CornerRadius(2f, 2f),
            )
        }
        drawRect(classColor, topLeft = Offset(590f, 176f), size = Size(320f, 11f))
        drawRect(Color(0xFF526473).copy(alpha = 0.55f), topLeft = Offset(590f, 187f), size = Size(320f, 14f))
        drawLine(Color(0xFF506270).copy(alpha = 0.35f), Offset(690f, 145f), Offset(690f, 185f), strokeWidth = 2f)
        drawLine(Color(0xFF506270).copy(alpha = 0.35f), Offset(794f, 145f), Offset(794f, 185f), strokeWidth = 2f)
    }
    val rearRoof = Path().apply {
        moveTo(560f, 108f)
        lineTo(885f, 89f)
        lineTo(886f, 81f)
        lineTo(568f, 99f)
        close()
    }
    drawPath(rearRoof, roof)
    drawPath(rearRoof, outline, style = Stroke(1.2f))

    // Overhead catenary and pantograph.
    drawLine(ui.muted.copy(alpha = 0.20f), Offset(0f, 38f), Offset(900f, 28f), strokeWidth = 1.6f)
    val panto = Path().apply {
        moveTo(390f, 100f)
        lineTo(412f, 55f)
        lineTo(438f, 55f)
        lineTo(458f, 99f)
    }
    drawPath(panto, ui.muted.copy(alpha = 0.8f), style = Stroke(2.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawLine(ui.muted.copy(alpha = 0.8f), Offset(406f, 55f), Offset(443f, 55f), strokeWidth = 2.8f, cap = StrokeCap.Round)

    // Bogies and wheels; the body skirt covers their upper half.
    for (x in listOf(235f, 500f)) {
        drawRoundRect(
            color = Color(0xFF2B3238),
            topLeft = Offset(x, 205f),
            size = Size(92f, 20f),
            cornerRadius = CornerRadius(8f, 8f),
        )
        drawCircle(Color(0xFF101518), 14f, Offset(x + 22f, 225f))
        drawCircle(Color(0xFF4A535B), 8f, Offset(x + 22f, 225f))
        drawCircle(Color(0xFF1A1E22), 5f, Offset(x + 22f, 225f))
        drawCircle(Color(0xFF101518), 14f, Offset(x + 69f, 225f))
        drawCircle(Color(0xFF4A535B), 8f, Offset(x + 69f, 225f))
        drawCircle(Color(0xFF1A1E22), 5f, Offset(x + 69f, 225f))
    }

    // Main nose car.
    val body = Path().apply {
        moveTo(24f, 198f)
        cubicTo(39f, 168f, 82f, 128f, 170f, 113f)
        lineTo(574f, 99f)
        cubicTo(584f, 99f, 590f, 105f, 590f, 115f)
        lineTo(590f, 207f)
        cubicTo(590f, 213f, 584f, 217f, 576f, 217f)
        lineTo(115f, 217f)
        cubicTo(75f, 217f, 45f, 215f, 30f, 206f)
        cubicTo(25f, 203f, 23f, 201f, 24f, 198f)
        close()
    }
    drawPath(
        path = body,
        brush = Brush.verticalGradient(
            colors = listOf(bodyTop, bodyMid, bodyLow),
            startY = 100f,
            endY = 217f,
        ),
    )
    drawPath(body, outline, style = Stroke(1.6f, join = StrokeJoin.Round))

    clipPath(body) {
        // Dark side window belt and individual reflective windows.
        drawRoundRect(
            color = Color(0xFF0A202C),
            topLeft = Offset(188f, 124f),
            size = Size(374f, 30f),
            cornerRadius = CornerRadius(8f, 8f),
        )
        for (i in 0..5) {
            val x = 208f + i * 58f
            drawRoundRect(
                color = glass,
                topLeft = Offset(x, 128f),
                size = Size(46f, 21f),
                cornerRadius = CornerRadius(4f, 4f),
            )
            drawRoundRect(
                color = glassGlow.copy(alpha = 0.55f),
                topLeft = Offset(x + 4f, 129f),
                size = Size(34f, 4f),
                cornerRadius = CornerRadius(2f, 2f),
            )
        }
        // Streamlined cab glazing.
        val cab = Path().apply {
            moveTo(75f, 166f)
            cubicTo(93f, 145f, 126f, 128f, 165f, 122f)
            lineTo(183f, 122f)
            lineTo(142f, 163f)
            close()
        }
        drawPath(cab, glass)
        val cabGlint = Path().apply {
            moveTo(94f, 157f)
            cubicTo(110f, 140f, 136f, 128f, 160f, 125f)
            lineTo(148f, 136f)
            cubicTo(126f, 140f, 112f, 149f, 103f, 160f)
            close()
        }
        drawPath(cabGlint, Color.White.copy(alpha = 0.25f))
        drawRect(classColor, topLeft = Offset(0f, 178f), size = Size(600f, 11f))
        drawRect(Color(0xFF536775).copy(alpha = 0.58f), topLeft = Offset(0f, 189f), size = Size(600f, 16f))
        // Body seams and door edges.
        for (x in listOf(304f, 466f, 548f)) {
            drawLine(Color(0xFF4E606C).copy(alpha = 0.34f), Offset(x, 123f), Offset(x, 205f), strokeWidth = 2f)
        }
        // Roof highlight along the shoulder.
        drawLine(
            color = Color.White.copy(alpha = if (light) 0.9f else 0.42f),
            start = Offset(176f, 126f),
            end = Offset(560f, 112f),
            strokeWidth = 2.4f,
            cap = StrokeCap.Round,
        )
    }

    // Roof plane, catching more light.
    val mainRoof = Path().apply {
        moveTo(170f, 113f)
        lineTo(574f, 99f)
        lineTo(582f, 88f)
        lineTo(183f, 103f)
        cubicTo(178f, 106f, 173f, 109f, 170f, 113f)
        close()
    }
    drawPath(mainRoof, roof)
    drawPath(mainRoof, outline, style = Stroke(1.2f))

    // Articulation seam between cars.
    drawLine(Color(0xFF43535E).copy(alpha = 0.55f), Offset(580f, 101f), Offset(580f, 211f), strokeWidth = 4f)

    // Lower front skirt and headlight bloom.
    val bumper = Path().apply {
        moveTo(26f, 198f)
        cubicTo(35f, 210f, 78f, 218f, 118f, 218f)
        lineTo(200f, 218f)
        lineTo(190f, 204f)
        lineTo(40f, 200f)
        close()
    }
    drawPath(bumper, Color(0xFF1D2A32).copy(alpha = 0.9f))
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFFFE39A).copy(alpha = 0.48f),
                Color(0xFFFFC53D).copy(alpha = 0.10f),
                Color.Transparent,
            ),
            center = Offset(58f, 188f),
            radius = 52f,
        ),
        radius = 52f,
        center = Offset(58f, 188f),
    )
    drawOval(Color(0xFFFFE7AD), Offset(51f, 182f), Size(16f, 8f))
    drawOval(Color(0xFFFFC53D), Offset(54f, 184f), Size(10f, 4f))
    drawOval(Color(0xFFFFE7AD), Offset(51f, 195f), Size(12f, 5f))

    // A couple of speed traces at the tail.
    for (i in 0..2) {
        drawLine(
            Color(0xFF2CC8E6).copy(alpha = 0.20f - i * 0.04f),
            Offset(610f + i * 40f, 72f + i * 12f),
            Offset(730f + i * 30f, 68f + i * 12f),
            strokeWidth = 3f,
            cap = StrokeCap.Round,
        )
    }
}
