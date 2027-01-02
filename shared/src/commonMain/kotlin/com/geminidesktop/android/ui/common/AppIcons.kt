package com.geminidesktop.android.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Claude-style sleek thin rounded-cap `+` icon matching the leftmost composer button.
 */
@Composable
fun ClaudePlusIcon(
    tint: Color,
    modifier: Modifier = Modifier.size(17.dp),
    strokeWidth: Dp = 1.5.dp
) {
    Canvas(modifier = modifier) {
        val sw = strokeWidth.toPx()
        val pad = sw / 2f
        val cx = size.width / 2f
        val cy = size.height / 2f

        drawLine(
            color = tint,
            start = Offset(pad, cy),
            end = Offset(size.width - pad, cy),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = Offset(cx, pad),
            end = Offset(cx, size.height - pad),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
    }
}

/**
 * Official Gemini App closed vertical standing notebook icon.
 */
@Composable
fun GeminiNotebookIcon(
    tint: Color,
    modifier: Modifier = Modifier.size(22.dp)
) {
    Canvas(modifier = modifier) {
        val sw = 1.65.dp.toPx()
        val stroke = Stroke(
            width = sw,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
        val w = size.width
        val h = size.height

        // Front closed vertical cover (~76% width) with gentle rounded corners
        val coverLeft = w * 0.14f
        val coverRight = w * 0.72f
        val coverTop = h * 0.12f
        val coverBottom = h * 0.88f
        val r = w * 0.08f

        val frontCover = Path().apply {
            moveTo(coverLeft + r, coverTop)
            lineTo(coverRight - r, coverTop)
            quadraticTo(coverRight, coverTop, coverRight, coverTop + r)
            lineTo(coverRight, coverBottom - r)
            quadraticTo(coverRight, coverBottom, coverRight - r, coverBottom)
            lineTo(coverLeft + r, coverBottom)
            quadraticTo(coverLeft, coverBottom, coverLeft, coverBottom - r)
            lineTo(coverLeft, coverTop + r)
            quadraticTo(coverLeft, coverTop, coverLeft + r, coverTop)
            close()
        }
        drawPath(path = frontCover, color = tint, style = stroke)

        // Subtle vertical spine groove near left edge
        drawLine(
            color = tint,
            start = Offset(w * 0.28f, coverTop + sw * 0.2f),
            end = Offset(w * 0.28f, coverBottom - sw * 0.2f),
            strokeWidth = sw * 0.8f,
            cap = StrokeCap.Round
        )

        // Secondary page-edge / back-cover outline along the right side
        val backRight = w * 0.86f
        val backPath = Path().apply {
            moveTo(coverRight, coverTop + h * 0.06f)
            lineTo(backRight - r * 0.6f, coverTop + h * 0.06f)
            quadraticTo(backRight, coverTop + h * 0.06f, backRight, coverTop + h * 0.06f + r)
            lineTo(backRight, coverBottom - h * 0.06f - r)
            quadraticTo(backRight, coverBottom - h * 0.06f, backRight - r * 0.6f, coverBottom - h * 0.06f)
            lineTo(coverRight, coverBottom - h * 0.06f)
        }
        drawPath(path = backPath, color = tint, style = stroke)
    }
}

/**
 * Official Gemini App outlined filter funnel icon.
 */
@Composable
fun GeminiFunnelIcon(
    tint: Color,
    modifier: Modifier = Modifier.size(20.dp)
) {
    Canvas(modifier = modifier) {
        val sw = 1.6.dp.toPx()
        val stroke = Stroke(
            width = sw,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
        val w = size.width
        val h = size.height

        val path = Path().apply {
            // Rounded top rim left -> right
            moveTo(w * 0.14f, h * 0.22f)
            quadraticTo(w * 0.14f, h * 0.16f, w * 0.20f, h * 0.16f)
            lineTo(w * 0.80f, h * 0.16f)
            quadraticTo(w * 0.86f, h * 0.16f, w * 0.86f, h * 0.22f)
            // Taper smoothly to right spout
            lineTo(w * 0.58f, h * 0.52f)
            // Right vertical spout down to rounded bottom
            lineTo(w * 0.58f, h * 0.80f)
            quadraticTo(w * 0.58f, h * 0.86f, w * 0.50f, h * 0.86f)
            quadraticTo(w * 0.42f, h * 0.86f, w * 0.42f, h * 0.80f)
            // Left vertical spout back up
            lineTo(w * 0.42f, h * 0.52f)
            // Close back up to left rim
            close()
        }
        drawPath(path = path, color = tint, style = stroke)
    }
}

/**
 * Official Gemini App upright outlined pushpin / thumbtack icon.
 */
@Composable
fun GeminiPinIcon(
    tint: Color,
    modifier: Modifier = Modifier.size(20.dp)
) {
    Canvas(modifier = modifier) {
        val sw = 1.55.dp.toPx()
        val stroke = Stroke(
            width = sw,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
        val w = size.width
        val h = size.height

        val headPath = Path().apply {
            moveTo(w * 0.30f, h * 0.14f)
            lineTo(w * 0.70f, h * 0.14f)
            moveTo(w * 0.38f, h * 0.14f)
            lineTo(w * 0.38f, h * 0.38f)
            lineTo(w * 0.24f, h * 0.54f)
            lineTo(w * 0.24f, h * 0.59f)
            lineTo(w * 0.76f, h * 0.59f)
            lineTo(w * 0.76f, h * 0.54f)
            lineTo(w * 0.62f, h * 0.38f)
            lineTo(w * 0.62f, h * 0.14f)
        }
        drawPath(path = headPath, color = tint, style = stroke)

        drawLine(
            color = tint,
            start = Offset(w * 0.50f, h * 0.59f),
            end = Offset(w * 0.50f, h * 0.88f),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
    }
}

/**
 * Official Gemini App bottom-right FAB compose icon (open rounded circle + diagonal pencil).
 */
@Composable
fun GeminiComposeIcon(
    tint: Color,
    modifier: Modifier = Modifier.size(20.dp)
) {
    Canvas(modifier = modifier) {
        val sw = 1.75.dp.toPx()
        val stroke = Stroke(
            width = sw,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
        val w = size.width
        val h = size.height
        val pad = sw * 0.8f
        val oval = Rect(
            left = pad,
            top = pad + h * 0.04f,
            right = w - pad - w * 0.04f,
            bottom = h - pad
        )

        // Open circle / arc leaving top-right quadrant clear for the diagonal pencil
        val arcPath = Path().apply {
            arcTo(
                rect = oval,
                startAngleDegrees = -22f,
                sweepAngleDegrees = 290f,
                forceMoveTo = false
            )
        }
        drawPath(path = arcPath, color = tint, style = stroke)

        // Diagonal pencil tip approaching center-left, body exiting top-right
        val pencilPath = Path().apply {
            moveTo(w * 0.44f, h * 0.54f)
            lineTo(w * 0.78f, h * 0.18f)
            quadraticTo(w * 0.84f, h * 0.12f, w * 0.90f, h * 0.18f)
            quadraticTo(w * 0.94f, h * 0.24f, w * 0.88f, h * 0.30f)
            lineTo(w * 0.54f, h * 0.64f)
            lineTo(w * 0.40f, h * 0.68f)
            close()
        }
        drawPath(path = pencilPath, color = tint, style = stroke)
    }
}
