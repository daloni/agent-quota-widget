package dev.daloni.aqw.app

import android.content.Context
import android.content.ContextWrapper
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import dev.daloni.aqw.app.work.RefreshWorker
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

class RefreshWorkerTest {
    @Test
    fun builtWorkerDelegatesAndReturnsWorkManagerResult() = runTest {
        val context = object : ContextWrapper(null) {
            override fun getApplicationContext(): Context = this
        }
        var attempts = 0
        val factory = object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters,
            ): ListenableWorker = RefreshWorker(appContext, workerParameters) { ++attempts > 1 }
        }
        val builder = TestListenableWorkerBuilder<RefreshWorker>(context).setWorkerFactory(factory)
        assertEquals(ListenableWorker.Result.retry(), builder.build().doWork())
        assertEquals(ListenableWorker.Result.success(), builder.build().doWork())
        assertEquals(2, attempts)
    }
}
