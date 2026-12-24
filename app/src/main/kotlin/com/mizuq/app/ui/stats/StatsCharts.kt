package com.mizuq.app.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mizuq.app.ui.theme.LocalMizuqLedgerColors
import com.mizuq.domain.money.Money
import com.mizuq.domain.stats.MonthlyTrendPoint
import java.time.format.TextStyle
import java.util.Locale

/** Multi-segment ring chart with center total label and crisp segment gaps. */
@Composable
fun CategoryDonutChart(
    segments: List<DonutSegment>,
    totalPaise: Long,
    centerCaption: String,
    modifier: Modifier = Modifier,
    diameter: Dp = 164.dp,
    strokeWidth: Dp = 18.dp,
) {
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(modifier = modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val stroke = strokeWidth.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(inset, inset)
            if (segments.isEmpty()) {
                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke),
                )
            } else {
                val gapDeg = if (segments.size > 1) 3f else 0f
                var startDeg = -90f
                segments.forEach { seg ->
                    val rawSweep = (seg.shareFraction.coerceIn(0f, 1f) * 360f)
                    val sweep = (rawSweep - gapDeg).coerceAtLeast(1.5f)
                    drawArc(
                        color = seg.color,
                        startAngle = startDeg,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style =
                            Stroke(
                                width = stroke,
                                cap =
                                    if (segments.size ==
                                        1
                                    ) {
                                        StrokeCap.Round
                                    } else {
                                        StrokeCap.Butt
                                    },
                            ),
                    )
                    startDeg += rawSweep
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = centerCaption,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = Money.formatInr(totalPaise, showTrailingZeroPaise = false),
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum", fontSize = 19.sp),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** Horizontal proportional bar rendered cleanly via Compose Canvas. */
@Composable
fun ProportionalBar(
    fraction: Float,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
) {
    val clamped = fraction.coerceIn(0f, 1f)
    Canvas(modifier = modifier.fillMaxWidth().height(7.dp)) {
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(color = trackColor, size = size, cornerRadius = radius)
        if (clamped > 0f) {
            val barWidth = (size.width * clamped).coerceAtLeast(size.height)
            drawRoundRect(
                color = color,
                size = Size(barWidth.coerceAtMost(size.width), size.height),
                cornerRadius = radius,
            )
        }
    }
}

/** Grouped vertical bar chart comparing monthly income and expense across up to 12 months. */
@Composable
fun MonthlyTrendChart(
    points: List<MonthlyTrendPoint>,
    modifier: Modifier = Modifier,
) {
    val ledgerColors = LocalMizuqLedgerColors.current
    val baselineColor = ledgerColors.hairline
    val maxVal =
        points
            .maxOfOrNull { maxOf(it.incomePaise, it.expensePaise) }
            ?.coerceAtLeast(1L)
            ?.toFloat() ?: 1f

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(modifier = Modifier.fillMaxWidth().height(148.dp)) {
            val count = points.size.coerceAtLeast(1)
            val slotWidth = size.width / count
            val barWidth = (slotWidth * 0.30f).coerceAtLeast(5f)
            val gap = (slotWidth * 0.08f).coerceAtLeast(2f)
            val chartHeight = size.height - 6f

            drawLine(
                color = baselineColor,
                start = Offset(0f, chartHeight),
                end = Offset(size.width, chartHeight),
                strokeWidth = 2f,
            )

            points.forEachIndexed { idx, pt ->
                val centerX = slotWidth * idx + slotWidth / 2f
                val incHeight = (pt.incomePaise.toFloat() / maxVal) * chartHeight
                val expHeight = (pt.expensePaise.toFloat() / maxVal) * chartHeight
                if (incHeight > 0f) {
                    drawRoundRect(
                        color = ledgerColors.income,
                        topLeft = Offset(centerX - gap / 2f - barWidth, chartHeight - incHeight),
                        size = Size(barWidth, incHeight),
                        cornerRadius = CornerRadius(6f, 6f),
                    )
                }
                if (expHeight > 0f) {
                    drawRoundRect(
                        color = ledgerColors.expense,
                        topLeft = Offset(centerX + gap / 2f, chartHeight - expHeight),
                        size = Size(barWidth, expHeight),
                        cornerRadius = CornerRadius(6f, 6f),
                    )
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            points.forEach { pt ->
                val label =
                    pt.yearMonth.month
                        .getDisplayName(TextStyle.NARROW, Locale.ENGLISH)
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Single-series vertical bar chart that spotlights the peak bucket for rapid pattern scanning. */
@Composable
fun DistributionBarChart(
    values: List<Long>,
    labels: List<String>,
    barColor: Color,
    modifier: Modifier = Modifier,
) {
    val baselineColor = LocalMizuqLedgerColors.current.hairline
    val maxRaw = values.maxOrNull() ?: 0L
    val maxVal = maxRaw.coerceAtLeast(1L).toFloat()

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(modifier = Modifier.fillMaxWidth().height(98.dp)) {
            val count = values.size.coerceAtLeast(1)
            val slotWidth = size.width / count
            val barWidth = (slotWidth * 0.62f).coerceAtLeast(3f)
            val chartHeight = size.height - 4f

            drawLine(
                color = baselineColor,
                start = Offset(0f, chartHeight),
                end = Offset(size.width, chartHeight),
                strokeWidth = 2f,
            )
            values.forEachIndexed { idx, value ->
                if (value > 0L) {
                    val h = (value.toFloat() / maxVal) * chartHeight
                    val left = slotWidth * idx + (slotWidth - barWidth) / 2f
                    val isPeak = value == maxRaw && maxRaw > 0L
                    drawRoundRect(
                        color = if (isPeak) barColor else barColor.copy(alpha = 0.36f),
                        topLeft = Offset(left, chartHeight - h),
                        size = Size(barWidth, h),
                        cornerRadius = CornerRadius(6f, 6f),
                    )
                }
            }
        }
        if (labels.isNotEmpty()) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                labels.forEach { text ->
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
