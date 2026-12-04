package dev.daloni.aqw.widget.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.color.ColorProvider
import dev.daloni.aqw.widget.QuotaLevel
import dev.daloni.aqw.widget.WidgetBar
import kotlin.math.roundToInt

@Composable
internal fun QuotaBar(bar: WidgetBar, compact: Boolean, showLabel: Boolean = true, large: Boolean = false) {
    val colors = GlanceTheme.colors
    val left = bar.remaining
    val color = when {
        bar.dimmed || left == null -> colors.onSurfaceVariant
        else -> QuotaLevel.of(left).let { ColorProvider(day = it.day, night = it.night) }
    }
    Column(GlanceModifier.fillMaxWidth().padding(bottom = if (compact) 2.dp else 4.dp)) {
        if (large) {
            // Big layout: the header already says "% left", so show just the number, large and colored.
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Text(bar.label, modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(color = colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1)
                Text(left?.let { "${it.roundToInt()}%" } ?: "—",
                    style = TextStyle(color = color, fontSize = 18.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            }
            Spacer(GlanceModifier.height(3.dp))
        } else Row(GlanceModifier.fillMaxWidth()) {
            if (showLabel) Text(bar.label, modifier = GlanceModifier.defaultWeight(),
                style = TextStyle(color = colors.onSurface, fontSize = 10.sp), maxLines = 1)
            Text(left?.let { "${it.roundToInt()}% left" } ?: "—", style = TextStyle(color = color, fontSize = 10.sp), maxLines = 1)
        }
        LinearProgressIndicator((left?.toFloat() ?: 0f) / 100f,
            modifier = GlanceModifier.fillMaxWidth().height(if (large) 6.dp else 3.dp),
            color = color, backgroundColor = colors.surfaceVariant)
        if (large) Spacer(GlanceModifier.height(3.dp))
        if (!compact && bar.resetText != null) {
            Text(bar.resetText, style = TextStyle(color = colors.onSurfaceVariant, fontSize = if (large) 11.sp else 9.sp), maxLines = 1)
        }
    }
}

@Composable
internal fun QuotaLine(bar: WidgetBar) {
    val colors = GlanceTheme.colors
    val left = bar.remaining
    val color = when {
        bar.dimmed || left == null -> colors.onSurfaceVariant
        else -> QuotaLevel.of(left).let { ColorProvider(day = it.day, night = it.night) }
    }
    // Label, bar and percent on one line so both windows fit in a 1-cell-high widget.
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(bar.label, modifier = GlanceModifier.width(26.dp),
            style = TextStyle(color = colors.onSurfaceVariant, fontSize = 9.sp), maxLines = 1)
        LinearProgressIndicator((left?.toFloat() ?: 0f) / 100f,
            modifier = GlanceModifier.defaultWeight().height(3.dp), color = color, backgroundColor = colors.surfaceVariant)
        Text(left?.let { "${it.roundToInt()}% left" } ?: "—", modifier = GlanceModifier.padding(start = 3.dp),
            style = TextStyle(color = color, fontSize = 9.sp), maxLines = 1)
    }
}
