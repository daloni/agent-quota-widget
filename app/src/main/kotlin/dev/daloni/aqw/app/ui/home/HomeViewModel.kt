package dev.daloni.aqw.app.ui.home

import android.content.Context
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dev.daloni.aqw.app.work.WorkScheduler
import kotlinx.coroutines.flow.combine

internal class HomeViewModel(context: Context) {
    private val app = context.applicationContext
    private val manager = WorkManager.getInstance(app)

    val refreshing = combine(
        manager.getWorkInfosForUniqueWorkFlow(WorkScheduler.IMMEDIATE),
        manager.getWorkInfosForUniqueWorkFlow(WorkScheduler.PERIODIC),
    ) { immediate, periodic ->
        (immediate + periodic).any { it.state == WorkInfo.State.RUNNING }
    }

    fun refresh() = WorkScheduler.refreshNow(app)
}
