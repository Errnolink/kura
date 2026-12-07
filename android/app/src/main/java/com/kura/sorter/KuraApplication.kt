package com.kura.sorter

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationStartInfo
import android.os.Build
import android.os.ProfilingManager
import android.os.ProfilingTrigger
import com.kura.sorter.data.db.KuraStore
import com.kura.sorter.storage.FileMover
import com.kura.sorter.worker.WatchScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class KuraApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var store: KuraStore
        private set

    @Volatile
    var lastStartupSummary: String = "Measuring..."
        private set

    override fun onCreate() {
        super.onCreate()
        store = KuraStore(this)
        registerDiagnostics()

        appScope.launch {
            store.ensureInitialized()
            runCatching {
                FileMover.kuraRoot().mkdirs()
                File(FileMover.kuraRoot(), "models").mkdirs()
                File(FileMover.kuraRoot(), "exports").mkdirs()
                for (b in store.targetBuckets.value) {
                    FileMover.ensureNoMedia(File(b.targetPath), b.useNoMedia)
                }
            }
            if (store.settings.value.watchEnabled) {
                WatchScheduler.scheduleContentTrigger(this@KuraApplication)
                WatchScheduler.schedulePeriodicSafetyNet(this@KuraApplication)
            }
        }
    }

    private fun registerDiagnostics() {
        runCatching {
            val am = getSystemService(ActivityManager::class.java)
            am?.addApplicationStartInfoCompletionListener(mainExecutor) { info ->
                val kind = when (info.startType) {
                    ApplicationStartInfo.START_TYPE_COLD -> "Cold"
                    ApplicationStartInfo.START_TYPE_WARM -> "Warm"
                    ApplicationStartInfo.START_TYPE_HOT -> "Hot"
                    else -> "Start"
                }
                val ts = info.startupTimestamps
                val t0 = ts[ApplicationStartInfo.START_TIMESTAMP_LAUNCH]
                val tEnd = ts[ApplicationStartInfo.START_TIMESTAMP_FULLY_DRAWN]
                    ?: ts[ApplicationStartInfo.START_TIMESTAMP_FIRST_FRAME]
                lastStartupSummary = if (t0 != null && tEnd != null && tEnd >= t0) {
                    "$kind ${(tEnd - t0) / 1_000_000L} ms"
                } else {
                    kind
                }
            }
        }
        if (Build.VERSION.SDK_INT >= 36) {
            runCatching {
                val pm = getSystemService(ProfilingManager::class.java)
                pm?.addProfilingTriggers(
                    listOf(
                        ProfilingTrigger.Builder(ProfilingTrigger.TRIGGER_TYPE_APP_FULLY_DRAWN)
                            .build()
                    )
                )
            }
        }
    }
}
