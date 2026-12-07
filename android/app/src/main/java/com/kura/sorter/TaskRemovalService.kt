package com.kura.sorter

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.os.Process
import com.kura.sorter.worker.WatchScheduler

class TaskRemovalService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    override fun onTaskRemoved(rootIntent: Intent?) {
        Thread {
            val app = applicationContext as KuraApplication
            app.store.ensureInitialized()
            WatchScheduler.stopForAppClose(app, rearmWatch = app.store.settings.value.watchEnabled)
            stopSelf()
            Process.killProcess(Process.myPid())
        }.start()
    }
}
