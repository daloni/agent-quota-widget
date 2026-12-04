package dev.daloni.aqw.widget

import androidx.glance.appwidget.GlanceAppWidgetReceiver

class QuotaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = QuotaGlanceWidget()
}
