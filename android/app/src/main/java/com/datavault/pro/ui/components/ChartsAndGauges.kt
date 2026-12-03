package com.datavault.pro.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.datavault.pro.model.BandwidthDayStat
import com.datavault.pro.ui.theme.VaultColors
import kotlin.math.max

@Composable
fun NodePulseGauge(
    isActive: Boolean,
    liveMbps: Double,
    effectiveRateInr: Double,
    networkLabel: String
) {
    val transition = rememberInfiniteTransition(label = "nodePulse")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulseVal"
    )
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweepVal"
    )

    Box(
        modifier = Modifier.size(190.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = size.minDimension * 0.34f

            if (isActive) {
                listOf(0f, 0.45f).forEach { offset ->
                    val phase = (pulse + offset) % 1f
                    val radius = baseRadius + (size.minDimension * 0.16f * phase)
                    drawCircle(
                        color = VaultColors.Emerald.copy(alpha = (1f - phase) * 0.45f),
                        radius = radius,
                        center = center,
                        style = Stroke(width = 3.dp.toPx())
                    )
                }
            }

            drawCircle(
                color = if (isActive) VaultColors.Emerald.copy(alpha = 0.25f) else VaultColors.BorderSubtle,
                radius = baseRadius,
                center = center,
                style = Stroke(width = 6.dp.toPx())
            )

            if (isActive) {
                drawArc(
                    brush = Brush.sweepGradient(
                        listOf(
                            VaultColors.Emerald,
                            VaultColors.Cyan,
                            Color.Transparent
                        )
                    ),
                    startAngle = sweep,
                    sweepAngle = 220f,
                    useCenter = false,
                    topLeft = Offset(center.x - baseRadius, center.y - baseRadius),
                    size = Size(baseRadius * 2, baseRadius * 2),
                    style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = if (isActive) "${"%.1f".format(liveMbps)} Mbps" else "PAUSED",
                color = if (isActive) VaultColors.Emerald else VaultColors.TextSecondary,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = "₹${"%.2f".format(effectiveRateInr)} / GB",
                color = VaultColors.Cyan,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = networkLabel,
                color = VaultColors.TextSecondary,
                fontSize = 10.sp
            )
        }
    }
}

@Composable
fun LiveThroughputChart(
    points: List<Float>,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(92.dp)
    ) {
        if (points.size < 2) return@Canvas
        val maxVal = max(10f, points.maxOrNull() ?: 40f)
        val stepX = size.width / (points.size - 1)
        val lineColor = if (isActive) VaultColors.Emerald else VaultColors.Cyan

        val path = Path()
        val fillPath = Path()

        points.forEachIndexed { index, v ->
            val x = index * stepX
            val y = size.height - ((v / maxVal) * (size.height * 0.8f)) - 8f
            if (index == 0) {
                path.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                val prevX = (index - 1) * stepX
                val prevY = size.height - ((points[index - 1] / maxVal) * (size.height * 0.8f)) - 8f
                val ctrlX = (prevX + x) / 2f
                path.cubicTo(ctrlX, prevY, ctrlX, y, x, y)
                fillPath.cubicTo(ctrlX, prevY, ctrlX, y, x, y)
            }
        }

        fillPath.lineTo(size.width, size.height)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.35f), Color.Transparent)
            )
        )
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

@Composable
fun SevenDayEarningsChart(
    days: List<BandwidthDayStat>,
    modifier: Modifier = Modifier
) {
    val maxEarned = max(10.0, days.maxOfOrNull { it.earnedInr } ?: 30.0)
    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .padding(horizontal = 4.dp)
        ) {
            if (days.isEmpty()) return@Canvas
            val slotWidth = size.width / days.size
            val barWidth = slotWidth * 0.46f

            days.forEachIndexed { idx, stat ->
                val ratio = (stat.earnedInr / maxEarned).toFloat().coerceIn(0.08f, 1f)
                val barHeight = size.height * 0.84f * ratio
                val left = idx * slotWidth + (slotWidth - barWidth) / 2f
                val top = size.height - barHeight
                val isToday = idx == days.lastIndex

                drawRoundRect(
                    brush = Brush.verticalGradient(
                        if (isToday) {
                            listOf(VaultColors.Emerald, VaultColors.Cyan)
                        } else {
                            listOf(VaultColors.Cyan.copy(alpha = 0.8f), VaultColors.Violet.copy(alpha = 0.6f))
                        }
                    ),
                    topLeft = Offset(left, top),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(10f, 10f)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            days.forEachIndexed { idx, stat ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "₹${stat.earnedInr.toInt()}",
                        color = if (idx == days.lastIndex) VaultColors.Emerald else VaultColors.TextPrimary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stat.label,
                        color = VaultColors.TextSecondary,
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}
