package com.tkleisas.videoedit.media

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * Keeps the process in the foreground while an export runs. The render work is
 * owned by [ExportController]; this service only provides the ongoing
 * notification and the foreground lifetime.
 */
class ExportService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            ExportController.cancel(this)
            return START_NOT_STICKY
        }
        val percent = intent?.getIntExtra(EXTRA_PERCENT, -1) ?: -1
        val notification = ExportNotifier.build(this, percent)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        }
        startForeground(ExportNotifier.NOTIFICATION_ID, notification, type)
        Log.i("VideoEditExport", "foreground service ready percent=$percent")
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        ExportNotifier.cancel(this)
        super.onDestroy()
    }

    companion object {
        const val EXTRA_PERCENT = "percent"
        const val ACTION_CANCEL = "com.tkleisas.videoedit.action.CANCEL_EXPORT"

        fun start(context: Context, percent: Int = -1) {
            val intent = Intent(context, ExportService::class.java)
                .putExtra(EXTRA_PERCENT, percent)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ExportService::class.java))
        }
    }
}
