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
import dev.dariondong.railtrail.data.JourneyStore
import dev.dariondong.railtrail.data.JourneySubscription
import dev.dariondong.railtrail.data.ModelRepo
import dev.dariondong.railtrail.data.journeyPosition
import dev.dariondong.railtrail.data.stationPosition
import dev.dariondong.railtrail.data.subscriptionPosition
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
        val journeys = JourneyStore.pruneExpired(app, now).filter { it.endMs > now }
        val enabled = NotificationManagerCompat.from(app).areNotificationsEnabled()
        if ((subs.isEmpty() && journeys.isEmpty()) || !enabled) {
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
        private const val CHANNEL_ID = "rail_subscription_live2"
        private const val FALLBACK_ID = 0x7A11
        private const val UPDATE_MS = 5_000L

        fun notificationId(sub: TrainSubscription): Int {
            val id = sub.id.hashCode() and 0x7fffffff
            return if (id == 0 || id == FALLBACK_ID) id + 1 else id
        }

        fun journeyNotificationId(j: JourneySubscription): Int {
            val id = ("J-" + j.id).hashCode() and 0x7fffffff
            return if (id == 0 || id == FALLBACK_ID) id + 2 else id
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
        val notices = currentNotices(now)
        val enabled = NotificationManagerCompat.from(this).areNotificationsEnabled()
        if (notices.isEmpty() || !enabled) {
            stopAll(fallback = foregroundId == null)
            return START_NOT_STICKY
        }
        if (foregroundId == null) {
            val first = notices.first()
            ServiceCompat.startForeground(this, first.id, first.notification, foregroundType())
            foregroundId = first.id
            posted.add(first.id)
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

    private data class Notice(val id: Int, val startMs: Long, val notification: Notification)

    private fun currentNotices(now: Long): List<Notice> {
        val subs = SubscriptionStore.pruneExpired(this, now).filter { it.endMs > now }
        val journeys = JourneyStore.pruneExpired(this, now).filter { it.endMs > now }
        val list = ArrayList<Notice>()
        for (s in subs) list.add(Notice(notificationId(s), s.startMs, build(s, now)))
        for (j in journeys) list.add(Notice(journeyNotificationId(j), j.startMs, buildJourney(j, now)))
        list.sortBy { it.startMs }
        return list
    }

    private suspend fun update() {
        val now = System.currentTimeMillis()
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            stopAll(fallback = false)
            return
        }
        val notices = currentNotices(now)
        if (notices.isEmpty()) {
            stopAll(fallback = false)
            return
        }
        val first = notices.first()
        if (foregroundId != first.id) {
            ServiceCompat.startForeground(this, first.id, first.notification, foregroundType())
            foregroundId = first.id
        } else {
            nm.notify(first.id, first.notification)
        }
        for (n in notices.drop(1)) nm.notify(n.id, n.notification)
        val ids = notices.map { it.id }.toSet()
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
        val title = when {
            now < sub.startMs -> "待发车 · ${sub.code}"
            now < sub.endMs -> "正在乘坐 · ${sub.code}"
            else -> "已到达 · ${sub.code}"
        }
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
        val percent = (progress / 10).coerceIn(0, 100)
        val route = if (full) "${sub.origin} → ${sub.destination}" else "${sub.startStation} → ${sub.endStation}"
        val position = ModelRepo.current?.let { subscriptionPosition(it, sub, now) }
        val content = position?.let { pos ->
            "当前：${pos.current}" + (pos.next?.let { " · 下一站：$it" } ?: "") + " · $text"
        } ?: "$route · $text"
        val targetMs = if (now < sub.startMs) sub.startMs else sub.endMs
        val countdown = now < sub.endMs
        val b = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(content)
            .setProgress(100, percent, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setAutoCancel(false)
            .setShowWhen(countdown)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setColor(0xFF12B7F5.toInt())
            .setContentIntent(pi)
            .setRequestPromotedOngoing(true)
            .setShortCriticalText(liveShortText)
        if (countdown) {
            b.setWhen(targetMs).setUsesChronometer(true).setChronometerCountDown(true)
        }
        if (Build.VERSION.SDK_INT >= 36) {
            b.setStyle(
                NotificationCompat.ProgressStyle()
                    .setProgress(percent)
                    .addProgressSegment(
                        NotificationCompat.ProgressStyle.Segment(100)
                            .setColor(0xFF12B7F5.toInt()),
                    )
                    .setStyledByProgress(true)
                    .setProgressIndeterminate(false),
            )
        } else {
            b.setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(content),
            )
        }
        return b.build()
    }

    private fun buildJourney(j: JourneySubscription, now: Long): Notification {
        ensureChannel()
        val codes = j.legs.joinToString(" → ") { it.code }
        val title = when {
            now < j.startMs -> "待出发 · $codes"
            now < j.endMs -> "正在中转 · $codes"
            else -> "已到达 · ${j.endStation}"
        }
        val startClock = fmtClock(cst(j.startMs).minutes)
        val endClock = fmtClock(cst(j.endMs).minutes)
        val currentLeg = j.legs.firstOrNull { now >= it.startMs && now < it.endMs }
        val nextLeg = j.legs.firstOrNull { now < it.startMs }
        val text = when {
            now < j.startMs -> {
                val rem = j.startMs - now
                if (rem < 60_000L) "即将发车" else "待发车 · 还有 ${fmtDur(rem / 60000.0)}"
            }
            now >= j.endMs -> "已到达 ${j.endStation}"
            currentLeg != null -> "运行中 · ${currentLeg.code} ${currentLeg.startStation} → ${currentLeg.endStation}"
            nextLeg != null -> "中转 · ${j.transferStation} · 等待 ${fmtDur((nextLeg.startMs - now) / 60000.0)}"
            else -> "运行中"
        }
        val progress = (j.progress(now) * 1000).toInt().coerceIn(0, 1000)
        val liveShortText = "中转 ${(progress / 10).coerceIn(0, 100)}%"
        val open = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val percent = (progress / 10).coerceIn(0, 100)
        val targetMs = if (now < j.startMs) j.startMs else j.endMs
        val countdown = now < j.endMs
        val position = ModelRepo.current?.let { journeyPosition(it, j, now) }
        val content = position?.let { pos ->
            "当前：${pos.current}" + (pos.next?.let { " · 下一站：$it" } ?: "") + " · $text"
        } ?: "${j.startStation} → ${j.endStation} · $text"
        val b = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(content)
            .setProgress(100, percent, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setAutoCancel(false)
            .setShowWhen(countdown)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setColor(0xFF12B7F5.toInt())
            .setContentIntent(pi)
            .setRequestPromotedOngoing(true)
            .setShortCriticalText(liveShortText)
        if (countdown) {
            b.setWhen(targetMs).setUsesChronometer(true).setChronometerCountDown(true)
        }
        if (Build.VERSION.SDK_INT >= 36) {
            b.setStyle(
                NotificationCompat.ProgressStyle()
                    .setProgress(percent)
                    .addProgressSegment(
                        NotificationCompat.ProgressStyle.Segment(100)
                            .setColor(0xFF12B7F5.toInt()),
                    )
                    .setStyledByProgress(true)
                    .setProgressIndeterminate(false),
            )
        } else {
            b.setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("$startClock ${j.startStation} → $endClock ${j.endStation} · $text"),
            )
        }
        return b.build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val ch = NotificationChannel(
            CHANNEL_ID,
            "车次订阅",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "订阅车次与中转行程的进度（实时活动）"
            enableVibration(false)
            setSound(null, null)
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
