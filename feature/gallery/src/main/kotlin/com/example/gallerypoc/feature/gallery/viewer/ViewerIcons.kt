package com.example.gallerypoc.feature.gallery.viewer

import androidx.compose.foundation.Canvas
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** Pause glyph; material-icons-core does not ship Pause. Tinted by LocalContentColor. */
@Composable
internal fun ViewerPauseIcon(
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    Canvas(modifier = modifier) {
        val barWidth = size.width * 0.19f
        val barHeight = size.height * 0.56f
        val top = (size.height - barHeight) / 2f
        val radius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
        drawRoundRect(
            color = tint,
            topLeft = Offset(size.width * 0.25f, top),
            size = Size(barWidth, barHeight),
            cornerRadius = radius,
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(size.width * 0.56f, top),
            size = Size(barWidth, barHeight),
            cornerRadius = radius,
        )
    }
}

/** Speaker glyph with sound waves when unmuted and an X when muted. Tinted by LocalContentColor. */
@Composable
internal fun ViewerSoundIcon(
    muted: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    Canvas(modifier = modifier) {
        val speaker = Path().apply {
            moveTo(size.width * 0.10f, size.height * 0.38f)
            lineTo(size.width * 0.28f, size.height * 0.38f)
            lineTo(size.width * 0.50f, size.height * 0.20f)
            lineTo(size.width * 0.50f, size.height * 0.80f)
            lineTo(size.width * 0.28f, size.height * 0.62f)
            lineTo(size.width * 0.10f, size.height * 0.62f)
            close()
        }
        drawPath(speaker, color = tint)

        val strokeWidth = 2.dp.toPx()
        if (muted) {
            drawLine(
                color = tint,
                start = Offset(size.width * 0.64f, size.height * 0.38f),
                end = Offset(size.width * 0.86f, size.height * 0.62f),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = tint,
                start = Offset(size.width * 0.86f, size.height * 0.38f),
                end = Offset(size.width * 0.64f, size.height * 0.62f),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round,
            )
        } else {
            drawArc(
                color = tint,
                startAngle = -45f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(size.width * 0.46f, size.height * 0.32f),
                size = Size(size.width * 0.28f, size.height * 0.36f),
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
            drawArc(
                color = tint,
                startAngle = -45f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(size.width * 0.44f, size.height * 0.20f),
                size = Size(size.width * 0.46f, size.height * 0.60f),
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
        }
    }
}
