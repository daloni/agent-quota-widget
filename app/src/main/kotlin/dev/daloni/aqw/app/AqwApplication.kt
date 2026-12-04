package dev.daloni.aqw.app

import android.app.Application
import dev.daloni.aqw.app.work.WorkScheduler
import dev.daloni.aqw.widget.QuotaWidgetHost

class AqwApplication : Application(), QuotaWidgetHost {
    internal val container by lazy { AppContainer(this) }
    override val widgetState get() = container.widgetState

    override fun onCreate() {
        super.onCreate()
        WorkScheduler.ensurePeriodic(this)
    }

    override fun enqueueWidgetRefresh() = WorkScheduler.refreshNow(this)
}
