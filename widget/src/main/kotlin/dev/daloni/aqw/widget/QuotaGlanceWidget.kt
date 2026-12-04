package dev.daloni.aqw.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.*
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import dev.daloni.aqw.widget.ui.QuotaBar
import dev.daloni.aqw.widget.ui.QuotaLine

class QuotaGlanceWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = context.applicationContext as? WidgetStateStore
        provideContent {
            val state = if (store == null) WidgetState() else {
                val value by store.widgetState.collectAsState(WidgetState())
                value
            }
            GlanceTheme { Content(state) }
        }
    }

    private companion object {
        val SMALL = DpSize(110.dp, 40.dp)
        val MEDIUM = DpSize(180.dp, 110.dp)
        val LARGE = DpSize(250.dp, 180.dp)
    }

    @Composable
    private fun Content(state: WidgetState) {
        val size = LocalSize.current
        val context = LocalContext.current
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.component?.let { actionStartActivity(it) }
        val base = GlanceModifier.fillMaxSize().appWidgetBackground().background(GlanceTheme.colors.widgetBackground)
            .padding(horizontal = 8.dp, vertical = if (size == SMALL) 3.dp else 6.dp)
        Column(base.let { if (open == null) it else it.clickable(open) }) {
            if (state.rows.isEmpty()) {
                Text(state.emptyText, style = TextStyle(color = GlanceTheme.colors.onSurface), maxLines = 1)
            } else if (size == SMALL) {
                Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    state.rows.take(3).forEach { row ->
                        Column(GlanceModifier.defaultWeight().padding(end = 3.dp)) {
                            val title = row.agentName.removeSuffix(" Code")
                            Text(title, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 10.sp,
                                fontWeight = FontWeight.Bold), maxLines = 1)
                            if (row.badge != null) {
                                Text(row.badge, style = TextStyle(color = GlanceTheme.colors.tertiary, fontSize = 9.sp), maxLines = 1)
                            }
                            // Session (5h) and weekly windows side by side as label + percent, no bars, to fit 1 cell high.
                            row.bars.filterNot { it.scoped }.take(2).forEach { QuotaLine(it) }
                        }
                    }
                }
            } else {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(state.updatedText, modifier = GlanceModifier.defaultWeight(),
                        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 10.sp), maxLines = 1)
                    Text("Refresh", modifier = GlanceModifier.clickable(actionRunCallback<RefreshAction>()).padding(horizontal = 4.dp),
                        style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 11.sp), maxLines = 1)
                }
                if (size == MEDIUM) {
                    Row(GlanceModifier.fillMaxWidth()) {
                        state.rows.take(3).forEach { row ->
                            Column(GlanceModifier.defaultWeight().padding(end = 4.dp)) {
                                RowTitle(row)
                                row.bars.filterNot { it.scoped }.take(2).forEach { QuotaBar(it, compact = true) }
                            }
                        }
                    }
                } else {
                    LazyColumn(GlanceModifier.fillMaxWidth().defaultWeight()) {
                        state.rows.forEach { row ->
                            item { RowTitle(row) }
                            row.bars.forEach { bar -> item { QuotaBar(bar, compact = false) } }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun RowTitle(row: WidgetRow) {
        Text(row.agentName, style = TextStyle(color = GlanceTheme.colors.onSurface,
            fontSize = 12.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        row.badge?.let {
            Text(it, style = TextStyle(color = GlanceTheme.colors.tertiary, fontSize = 10.sp), maxLines = 1)
        }
    }
}
