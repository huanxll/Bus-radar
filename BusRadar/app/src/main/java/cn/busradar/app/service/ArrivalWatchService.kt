package cn.busradar.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import cn.busradar.app.R
import cn.busradar.app.data.Repo
import cn.busradar.app.ui.MainActivity
import cn.busradar.app.util.Fmt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 到站提醒：前台服务里循环拉取线路实时位置，目标站还差 N 站时发通知。
 */
class ArrivalWatchService : Service() {

    companion object {
        private const val CHANNEL_WATCH = "watch"
        private const val CHANNEL_ALERT = "alert"
        private const val NOTI_WATCH = 1001
        private const val NOTI_ALERT = 1002

        fun start(
            context: Context,
            lineId: String,
            lineName: String,
            targetOrder: Int,
            targetName: String,
            leadStations: Int,
            cityId: String,
        ) {
            val intent = Intent(context, ArrivalWatchService::class.java).apply {
                putExtra("lineId", lineId)
                putExtra("lineName", lineName)
                putExtra("targetOrder", targetOrder)
                putExtra("targetName", targetName)
                putExtra("lead", leadStations)
                putExtra("cityId", cityId)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ArrivalWatchService::class.java))
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Repo.init(this)
        createChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        val lineId = intent.getStringExtra("lineId").orEmpty()
        val lineName = intent.getStringExtra("lineName").orEmpty()
        val targetName = intent.getStringExtra("targetName").orEmpty()
        val targetOrder = intent.getIntExtra("targetOrder", -1)
        val lead = intent.getIntExtra("lead", 2)
        val cityId = intent.getStringExtra("cityId").orEmpty().ifEmpty { Repo.cityId }

        startForeground(
            NOTI_WATCH,
            buildWatchNotification(
                "正在监控 $lineName",
                "${targetName} · 提前 $lead 站提醒",
            ),
        )

        job?.cancel()
        job = scope.launch {
            val deadline = System.currentTimeMillis() + 90 * 60 * 1000L
            while (System.currentTimeMillis() < deadline) {
                val detail = runCatching {
                    Repo.lineDetail(lineId, null, null, cityId)
                }.getOrNull()
                if (detail != null) {
                    val approaching = detail.buses.mapNotNull { bus ->
                        val left = Fmt.stationsLeft(bus, targetOrder)
                        val byStations = left >= 0 && left <= lead
                        // 站序不可信时，退化为“2 分钟内到站”
                        val byTime = left < 0 && bus.travelTime in 1..120
                        if (byStations || byTime) Triple(bus, left, bus.travelTime) else null
                    }.minByOrNull { if (it.third > 0) it.third else Int.MAX_VALUE }

                    if (approaching != null) {
                        val (_, left, travelTime) = approaching
                        notifyArrival(lineName, targetName, left, travelTime)
                        break
                    }
                }
                delay(20_000)
            }
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        job?.cancel()
        scope.launch { }.cancel()
        super.onDestroy()
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_WATCH, "到站提醒服务", NotificationManager.IMPORTANCE_LOW),
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERT, "公交到站提醒", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true)
                description = "公交即将到站时提醒"
            },
        )
    }

    private fun contentIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildWatchNotification(title: String, text: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_WATCH)
            .setSmallIcon(R.drawable.ic_bus)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentIntent())
            .build()

    private fun notifyArrival(lineName: String, targetName: String, stationsLeft: Int, seconds: Int) {
        val etaText = if (seconds > 0) "约 ${Fmt.eta(seconds)}" else "马上到站"
        val title = when {
            stationsLeft > 0 -> "$lineName 还有 $stationsLeft 站到 $targetName"
            stationsLeft == 0 -> "$lineName 已到 $targetName"
            else -> "$lineName 即将到达 $targetName"
        }
        val notification = NotificationCompat.Builder(this, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_bus)
            .setContentTitle(title)
            .setContentText("$etaText，请提前到站台候车")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(contentIntent())
            .build()
        val manager = getSystemService(NotificationManager::class.java)
        manager?.notify(NOTI_ALERT, notification)
    }
}
