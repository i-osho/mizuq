package com.mizuq.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mizuq.app.ui.theme.MizuqBadgeShape
import com.mizuq.app.ui.theme.MizuqCardShape
import com.mizuq.domain.money.Money

/** Borderless tonal Bento tile with guaranteed high-contrast primary `onSurface` content ink. */
@Composable
fun BentoTile(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    accentWash: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val surfaceMod =
        modifier
            .clip(MizuqCardShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    Surface(
        modifier = surfaceMod,
        shape = MizuqCardShape,
        color = containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        val washMod =
            if (accentWash != null) {
                Modifier.background(
                    Brush.verticalGradient(
                        colors = listOf(accentWash.copy(alpha = 0.14f), Color.Transparent),
                    ),
                )
            } else {
                Modifier
            }
        Column(modifier = washMod, content = content)
    }
}

/** Editorial split INR figure: whole rupees dominant, currency symbol and `.paise` restrained. */
@Composable
fun SplitRupeeAmount(
    amountPaise: Long,
    modifier: Modifier = Modifier,
    mainSize: TextUnit = 38.sp,
    secondarySize: TextUnit = 20.sp,
    color: Color = MaterialTheme.colorScheme.onSurface,
    mutedColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    forcePlus: Boolean = false,
) {
    val formatted = Money.formatInr(amountPaise)
    val isNegative = formatted.startsWith("-")
    val body = if (isNegative) formatted.removePrefix("-") else formatted
    val dotIdx = body.lastIndexOf('.')
    val wholePart = if (dotIdx >= 0) body.substring(0, dotIdx) else body
    val paisePart = if (dotIdx >= 0) body.substring(dotIdx) else ""
    val prefix =
        when {
            isNegative -> "\u2212"
            forcePlus && amountPaise > 0L -> "+"
            else -> ""
        }
    val rupeeSymbol = Money.INR_SYMBOL
    val digits = wholePart.removePrefix(rupeeSymbol)
    val text =
        buildAnnotatedString {
            withStyle(SpanStyle(fontSize = secondarySize, fontWeight = FontWeight.Medium, color = mutedColor)) {
                append(prefix)
                append(rupeeSymbol)
            }
            withStyle(
                SpanStyle(
                    fontSize = mainSize,
                    fontWeight = FontWeight.SemiBold,
                    color = color,
                    letterSpacing = (-1.0).sp,
                ),
            ) {
                append(digits)
            }
            if (paisePart.isNotEmpty()) {
                withStyle(SpanStyle(fontSize = secondarySize, fontWeight = FontWeight.Medium, color = mutedColor)) {
                    append(paisePart)
                }
            }
        }
    Text(
        text = text,
        style = TextStyle(fontFeatureSettings = "tnum", lineHeight = mainSize * 1.12f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** Squircle monogram or vector icon badge unifying Bento geometry across rows, home, and accounts. */
@Composable
fun BentoBadge(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    glyph: String? = null,
    icon: ImageVector? = null,
) {
    val fg = lerp(tint, MaterialTheme.colorScheme.onSurface, 0.28f)
    Box(
        modifier = modifier.size(size).clip(MizuqBadgeShape).background(tint.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(size * 0.48f),
            )
        } else {
            Text(
                text = glyph.orEmpty(),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = fg,
            )
        }
    }
}

/** Circular progress ring used for credit-card billing cycles and compact Bento gauges. */
@Composable
fun CycleRing(
    fraction: Float,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 54.dp,
    strokeWidth: Dp = 5.dp,
    centerLabel: String? = null,
) {
    val clamped = fraction.coerceIn(0f, 1f)
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val stroke = strokeWidth.toPx()
            val inset = stroke / 2f
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
            val topLeft = Offset(inset, inset)
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            if (clamped > 0f) {
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 360f * clamped,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
        if (centerLabel != null) {
            Text(
                text = centerLabel,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum", fontSize = 11.sp),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}

/** Compact inline alert pill ribbon with semantic status dot and optional secondary dismiss action. */
@Composable
fun BentoAlertRibbon(
    dotColor: Color,
    message: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Surface(
        modifier = modifier.fillMaxWidth().clip(MizuqCardShape).clickable(onClick = onAction),
        shape = MizuqCardShape,
        color = dotColor.copy(alpha = 0.12f),
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor))
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (secondaryLabel != null && onSecondary != null) {
                Text(
                    text = secondaryLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier =
                        Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onSecondary)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Surface(
                shape = CircleShape,
                color = dotColor,
                contentColor = MaterialTheme.colorScheme.background,
                modifier = Modifier.clickable(onClick = onAction),
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}
