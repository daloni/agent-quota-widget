package dev.daloni.aqw.widget.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.layout.*
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import dev.daloni.aqw.widget.WidgetBar
import kotlin.math.roundToInt

@Composable
internal fun QuotaBar(bar: WidgetBar, compact: Boolean, showLabel: Boolean = true) {
    val colors = GlanceTheme.colors
    val used = bar.percent
    val color = when {
        bar.dimmed || used == null -> colors.onSurfaceVariant
        used >= 90 -> colors.error
        used >= 70 -> colors.tertiary
        else -> colors.primary
    }
    Column(GlanceModifier.fillMaxWidth().padding(bottom = if (compact) 2.dp else 4.dp)) {
        Row(GlanceModifier.fillMaxWidth()) {
            if (showLabel) Text(bar.label, modifier = GlanceModifier.defaultWeight(),
                style = TextStyle(color = colors.onSurface, fontSize = 10.sp), maxLines = 1)
            Text(used?.let { "${it.roundToInt()}% used" } ?: "—", style = TextStyle(color = color, fontSize = 10.sp), maxLines = 1)
        }
        LinearProgressIndicator((used?.toFloat() ?: 0f) / 100f,
            modifier = GlanceModifier.fillMaxWidth().height(3.dp), color = color, backgroundColor = colors.surfaceVariant)
        if (!compact && bar.resetText != null) {
            Text(bar.resetText, style = TextStyle(color = colors.onSurfaceVariant, fontSize = 9.sp), maxLines = 1)
        }
    }
}

@Composable
internal fun QuotaLine(bar: WidgetBar) {
    val colors = GlanceTheme.colors
    val used = bar.percent
    val color = when {
        bar.dimmed || used == null -> colors.onSurfaceVariant
        used >= 90 -> colors.error
        used >= 70 -> colors.tertiary
        else -> colors.primary
    }
    // Label, bar and percent on one line so both windows fit in a 1-cell-high widget.
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(bar.label, modifier = GlanceModifier.width(26.dp),
            style = TextStyle(color = colors.onSurfaceVariant, fontSize = 9.sp), maxLines = 1)
        LinearProgressIndicator((used?.toFloat() ?: 0f) / 100f,
            modifier = GlanceModifier.defaultWeight().height(3.dp), color = color, backgroundColor = colors.surfaceVariant)
        Text(used?.let { "${it.roundToInt()}% used" } ?: "—", modifier = GlanceModifier.padding(start = 3.dp),
            style = TextStyle(color = color, fontSize = 9.sp), maxLines = 1)
    }
}
