package dev.dariondong.railtrail

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.dariondong.railtrail.data.SubscriptionStore
import dev.dariondong.railtrail.data.TrainSubscription
import dev.dariondong.railtrail.util.cst
import dev.dariondong.railtrail.util.fmtClock
import dev.dariondong.railtrail.util.fmtDur
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Starts/stops the ongoing progress notification service for saved subscriptions. */
object SubscriptionNotifier {
    fun refresh(context: Context) {
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        val subs = SubscriptionStore.pruneExpired(app, now).filter { it.endMs > now }
        val enabled = NotificationManagerCompat.from(app).areNotificationsEnabled()
        if (subs.isEmpty() || !enabled) {
            app.stopService(Intent(app, SubscriptionService::class.java))
            return
        }
        val intent = Intent(app, SubscriptionService::class.java).setAction(SubscriptionService.ACTION_REFRESH)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(app, intent)
            } else {
                app.startService(intent)
            }
        } catch (_: Exception) {
            // Background FGS starts can be refused on newer Android versions;
            // the next foreground refresh will try again.
        }
    }
}

class SubscriptionService : Service() {
    companion object {
        const val ACTION_REFRESH = "dev.dariondong.railtrail.SUBSCRIPTION_REFRESH"
        private const val CHANNEL_ID = "rail_subscription_progress"
        private const val FALLBACK_ID = 0x7A11
        private const val UPDATE_MS = 5_000L

        fun notificationId(sub: TrainSubscription): Int {
            val id = sub.id.hashCode() and 0x7fffffff
            return if (id == 0 || id == FALLBACK_ID) id + 1 else id
        }

        fun foregroundType(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loop: Job? = null
    private var foregroundId: Int? = null
    private val posted = mutableSetOf<Int>()
    private val nm by lazy { getSystemService(NotificationManager::class.java) }

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val now = System.currentTimeMillis()
        val subs = SubscriptionStore.pruneExpired(this, now).filter { it.endMs > now }
        val enabled = NotificationManagerCompat.from(this).areNotificationsEnabled()
        if (subs.isEmpty() || !enabled) {
            stopAll(fallback = foregroundId == null)
            return START_NOT_STICKY
        }
        if (foregroundId == null) {
            val first = subs.sortedBy { it.startMs }.first()
            val id = notificationId(first)
            ServiceCompat.startForeground(this, id, build(first, now), foregroundType())
            foregroundId = id
            posted.add(id)
        }
        loop?.cancel()
        loop = scope.launch {
            while (isActive) {
                update()
                delay(UPDATE_MS)
            }
        }
        return START_STICKY
    }

    private suspend fun update() {
        val now = System.currentTimeMillis()
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            stopAll(fallback = false)
            return
        }
        val subs = SubscriptionStore.pruneExpired(this, now)
            .filter { it.endMs > now }
            .sortedBy { it.startMs }
        if (subs.isEmpty()) {
            stopAll(fallback = false)
            return
        }
        val first = subs.first()
        val firstId = notificationId(first)
        val firstNotif = build(first, now)
        if (foregroundId != firstId) {
            ServiceCompat.startForeground(this, firstId, firstNotif, foregroundType())
            foregroundId = firstId
        } else {
            nm.notify(firstId, firstNotif)
        }
        for (s in subs.drop(1)) {
            nm.notify(notificationId(s), build(s, now))
        }
        val ids = subs.map { notificationId(it) }.toSet()
        for (id in posted - ids) nm.cancel(id)
        posted.clear()
        posted.addAll(ids)
    }

    private fun stopAll(fallback: Boolean) {
        loop?.cancel()
        loop = null
        if (fallback && foregroundId == null) {
            val n = NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle("车次订阅")
                .setContentText("正在同步行程")
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build()
            ServiceCompat.startForeground(this, FALLBACK_ID, n, foregroundType())
            posted.add(FALLBACK_ID)
        }
        posted.forEach { nm.cancel(it) }
        posted.clear()
        if (foregroundId != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
            foregroundId = null
        }
        stopSelf()
    }

    private fun build(sub: TrainSubscription, now: Long): Notification {
        ensureChannel()
        val full = sub.isFull
        val title = if (full) "${sub.code} ${sub.origin} → ${sub.destination}"
        else "${sub.code} ${sub.startStation} → ${sub.endStation}"
        val startClock = fmtClock(cst(sub.startMs).minutes)
        val endClock = fmtClock(cst(sub.endMs).minutes)
        val text = when {
            now < sub.startMs -> {
                val rem = sub.startMs - now
                if (rem < 60_000L) "$startClock ${sub.startStation} 发车 · 即将发车"
                else "$startClock ${sub.startStation} 发车 · 还有 ${fmtDur(rem / 60000.0)}"
            }
            now < sub.endMs -> {
                val rem = sub.endMs - now
                if (rem < 60_000L) "运行中 · 即将到达 ${sub.endStation}"
                else "运行中 · 距到达 ${sub.endStation} 还有 ${fmtDur(rem / 60000.0)}"
            }
            else -> "已到达 ${sub.endStation}"
        }
        val progress = (sub.progress(now) * 1000).toInt().coerceIn(0, 1000)
        val liveShortText = when {
            now < sub.startMs -> "${sub.code} 待发"
            now < sub.endMs -> "${sub.code} ${(progress / 10).coerceIn(0, 100)}%"
            else -> "${sub.code} 到达"
        }
        val open = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(text)
            .setSubText(if (full) "全程" else "区段")
            .setStyle(NotificationCompat.BigTextStyle().bigText("$startClock ${sub.startStation} → $endClock ${sub.endStation}\n$text"))
            .setProgress(1000, progress, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setColor(0xFF12B7F5.toInt())
            .setContentIntent(pi)
            // Android 16 Live Updates / status-bar chip. These are no-ops on
            // older releases; the notification remains a normal ongoing one.
            .setRequestPromotedOngoing(true)
            .setShortCriticalText(liveShortText)
            .build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val ch = NotificationChannel(
            CHANNEL_ID,
            "车次订阅",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "订阅车次的行程进度"
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(ch)
    }

    override fun onDestroy() {
        loop?.cancel()
        loop = null
        posted.forEach { runCatching { nm.cancel(it) } }
        posted.clear()
        foregroundId = null
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
