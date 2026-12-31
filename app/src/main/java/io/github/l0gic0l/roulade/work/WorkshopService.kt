package io.github.l0gic0l.roulade.work

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.l0gic0l.roulade.R
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Tells Android that a clip is being processed, so that it goes on with the app out of sight and the screen off, and shows how far it is. */
class WorkshopService : Service() {
    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private var following: Job? = null
    private var awake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == CANCEL) Workshop.cancel()
        val now = Workshop.work.value
        if (now !is Work.Running) { end(null); return START_NOT_STICKY }
        val type = if (Build.VERSION.SDK_INT >= 35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        // Android refuses when the hours it allows in a day are used up. The work then only goes on while the app is open.
        if (runCatching { ServiceCompat.startForeground(this, NOTICE, progress(now), type) }.isFailure) { end(null); return START_NOT_STICKY }
        if (awake == null) awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Roulade:processing").apply { acquire(LONGEST_MS) }
        if (following == null) following = scope.launch {
            // Android drops notices that change more often than this. What happens in between is skipped.
            Workshop.work.collect { w ->
                if (w is Work.Running) { notify(NOTICE, progress(w)); delay(1000) } else end(Workshop.ending)
            }
        }
        return START_NOT_STICKY
    }

    /** Android allows a few hours a day, and then a few seconds to stop. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Workshop.cancel("Android stops work in the background after six hours. Shorten the clip or pick a lower output resolution.")
        end(null)
    }

    private fun end(w: Work?) {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        if (!Workshop.watched) when (w) {
            is Work.Done -> notify(DONE_NOTICE, finished("The video is ready", w.outcome.name))
            is Work.Failed -> notify(DONE_NOTICE, finished("Processing stopped", w.why))
            else -> Unit
        }
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        awake?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    private fun notify(id: Int, n: Notification) {
        if (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) manager(this).notify(id, n)
    }

    private fun opening() = PendingIntent.getActivity(this, 0, packageManager.getLaunchIntentForPackage(packageName), PendingIntent.FLAG_IMMUTABLE)

    private fun progress(w: Work.Running) = builder(PROGRESS, "While processing", NotificationManager.IMPORTANCE_LOW)
        .setContentTitle(w.stage)
        .setContentText(w.etaSeconds?.let { timeLeft(it) })
        .setProgress(100, (w.progress * 100).roundToInt(), w.progress == 0f)
        .setOngoing(true).setOnlyAlertOnce(true)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        .addAction(0, "Cancel", PendingIntent.getService(this, 1, Intent(this, WorkshopService::class.java).setAction(CANCEL), PendingIntent.FLAG_IMMUTABLE))
        .build()

    private fun finished(title: String, text: String) = builder(FINISHED, "When it is done", NotificationManager.IMPORTANCE_DEFAULT)
        .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setAutoCancel(true).build()

    private fun builder(channel: String, name: String, importance: Int): NotificationCompat.Builder {
        manager(this).createNotificationChannel(NotificationChannel(channel, name, importance))
        return NotificationCompat.Builder(this, channel).setSmallIcon(R.drawable.ic_notice).setContentIntent(opening())
    }

    companion object {
        private const val PROGRESS = "progress"
        private const val FINISHED = "finished"
        private const val NOTICE = 1
        private const val DONE_NOTICE = 2
        internal const val CANCEL = "cancel"
        private const val LONGEST_MS = 6 * 3_600_000L

        private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

        /** Takes back the notice about the end of the work, once the app shows it. */
        fun forget(context: Context) = manager(context).cancel(DONE_NOTICE)
    }
}

/** "About 1:05 left" */
internal fun timeLeft(seconds: Int) = "About ${seconds / 60}:${"%02d".format(seconds % 60)} left"
