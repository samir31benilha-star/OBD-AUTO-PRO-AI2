package com.obdautopro.ai.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.obdautopro.ai.ui.theme.JetBrainsMonoFamily
import com.obdautopro.ai.ui.theme.ObdColors
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun RpmTachometerGauge(
    rpm: Double?,
    isSimulated: Boolean,
    modifier: Modifier = Modifier
) {
    val maxRpm = 8000f
    val targetFraction = ((rpm ?: 0.0).toFloat() / maxRpm).coerceIn(0f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(stiffness = 280f, dampingRatio = 0.8f),
        label = "rpm_sweep"
    )

    val activeColor = when {
        rpm == null -> ObdColors.TextMuted
        isSimulated -> ObdColors.Warning
        rpm >= 6200.0 -> ObdColors.Danger
        rpm >= 4800.0 -> ObdColors.Warning
        else -> ObdColors.Primary
    }

    Box(
        modifier = modifier.size(196.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 14.dp.toPx()
            val inset = strokePx / 2f + 8.dp.toPx()
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            val topLeft = Offset(inset, inset)

            val startAngle = 135f
            val totalSweep = 270f

            // Background track
            drawArc(
                color = ObdColors.CardElevated,
                startAngle = startAngle,
                sweepAngle = totalSweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            // Redline zone accent (6500 - 8000 RPM)
            drawArc(
                color = ObdColors.Danger.copy(alpha = 0.28f),
                startAngle = startAngle + totalSweep * 0.8f,
                sweepAngle = totalSweep * 0.2f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx * 0.65f, cap = StrokeCap.Round)
            )

            // Active RPM sweep
            if (rpm != null && animatedFraction > 0.005f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            ObdColors.Primary,
                            activeColor,
                            activeColor
                        )
                    ),
                    startAngle = startAngle,
                    sweepAngle = totalSweep * animatedFraction,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }

            // Tick marks every 1,000 RPM
            val radius = arcSize.width / 2f
            val center = Offset(size.width / 2f, size.height / 2f)
            for (i in 0..8) {
                val deg = startAngle + (totalSweep / 8f) * i
                val rad = Math.toRadians(deg.toDouble())
                val innerR = radius - 14.dp.toPx()
                val outerR = radius - 6.dp.toPx()
                val p1 = Offset(
                    center.x + (innerR * cos(rad)).toFloat(),
                    center.y + (innerR * sin(rad)).toFloat()
                )
                val p2 = Offset(
                    center.x + (outerR * cos(rad)).toFloat(),
                    center.y + (outerR * sin(rad)).toFloat()
                )
                drawLine(
                    color = if (i >= 7) ObdColors.Danger else ObdColors.TextMuted.copy(alpha = 0.6f),
                    start = p1,
                    end = p2,
                    strokeWidth = 2.dp.toPx()
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = rpm?.toInt()?.toString() ?: "---",
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 36.sp,
                color = if (rpm != null) ObdColors.TextPrimary else ObdColors.TextMuted
            )
            Text(
                text = if (isSimulated) "RPM • DEMO" else "RPM",
                style = MaterialTheme.typography.labelSmall,
                color = if (isSimulated) ObdColors.Warning else ObdColors.Primary,
                letterSpacing = 1.sp
            )
        }
    }
}
