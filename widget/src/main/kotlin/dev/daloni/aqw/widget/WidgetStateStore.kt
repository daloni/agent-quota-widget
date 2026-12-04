package dev.daloni.aqw.widget

import kotlinx.coroutines.flow.Flow

interface WidgetStateStore {
    val widgetState: Flow<WidgetState>
}

interface QuotaWidgetHost : WidgetStateStore {
    fun enqueueWidgetRefresh()
}
