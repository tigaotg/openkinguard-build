package io.github.tigaotg.openkinguard

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import io.github.tigaotg.openkinguard.security.protocol.FamilyGuardWire as Wire
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

internal object FamilyGuardNotifications {
    const val RUNNING = "okg_family_share_running_v1"
    private const val EVENTS = "okg_family_guard_events_v1"
    const val ID = 6110
    fun manager(context: Context) = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    fun enabled(context: Context): Boolean {
        val nm = manager(context)
        nm.createNotificationChannel(NotificationChannel(RUNNING, "家庭守护共享会话",
            NotificationManager.IMPORTANCE_LOW))
        return (Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED) && nm.areNotificationsEnabled() &&
            nm.getNotificationChannel(RUNNING)?.importance != NotificationManager.IMPORTANCE_NONE
    }
    fun ongoing(context: Context): Notification {
        val stop = PendingIntent.getService(context, 6110,
            Intent(context, FamilyGuardService::class.java).setAction(FamilyGuardService.STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open = PendingIntent.getActivity(context, 6111, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(context, RUNNING)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("OpenKinGuard 家庭守护已开启")
            .setContentText("您主动开启的限时会话；点击停止立即停止采集")
            .setVisibility(Notification.VISIBILITY_SECRET)
            .setOngoing(true).setContentIntent(open)
            .addAction(Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel, "停止共享", stop).build()).build()
    }
    fun notice(context: Context, name: String, text: String, key: String) {
        runCatching {
            val nm = manager(context)
            nm.createNotificationChannel(NotificationChannel(EVENTS, "家庭守护状态提醒",
                NotificationManager.IMPORTANCE_DEFAULT))
            if (!nm.areNotificationsEnabled()) return
            val open = PendingIntent.getActivity(context, 6112, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            nm.notify(6200 + (key.hashCode() and 0x7fff), Notification.Builder(context, EVENTS)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("家庭守护 · $name").setContentText(text)
                .setVisibility(Notification.VISIBILITY_SECRET)
                .setContentIntent(open).setAutoCancel(true).build())
        }
    }
}

/** A user-started foreground session, with no background restart or boot receiver. */
class FamilyGuardService : Service() {
    private val worker = Executors.newSingleThreadScheduledExecutor()
    private var task: ScheduledFuture<*>? = null
    private var lease = false
    @Volatile private var ending = false
    private val manager by lazy { S1Runtime.manager(applicationContext) }
    private val gps by lazy { S3GpsCapture(applicationContext) }
    override fun onCreate() { super.onCreate(); running = true }
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            endSession()
            return START_NOT_STICKY
        }
        if (task != null || ending) return START_NOT_STICKY
        val plan = manager.familyGuard.active()
        if (plan == null || !FamilyGuardNotifications.enabled(this) ||
            (plan.needsLocation && !gps.permitted())) {
            manager.familyGuard.end()
            manager.familyGuard.failure("会话未启动：需要可见的通知及对应定位权限")
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            val type = if (plan.needsLocation) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                else ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            startForeground(FamilyGuardNotifications.ID,
                FamilyGuardNotifications.ongoing(this), type)
            S1Runtime.attachFamilyForeground(this)
            lease = true
            task = worker.scheduleWithFixedDelay({ tick(plan.id) }, 0, 30, TimeUnit.SECONDS)
        } catch (e: Exception) {
            manager.familyGuard.end()
            manager.familyGuard.failure("系统拒绝启动守护会话：请从应用页面重新开启")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun tick(id: String) {
        val plan = manager.familyGuard.active()
        if (plan == null || plan.id != id || System.currentTimeMillis() >= plan.until || SystemClock.elapsedRealtime() >= plan.elapsedUntil ||
            (plan.recipients.isEmpty() && !plan.recordOwn && plan.zone == null && plan.deadline == 0L) ||
            !FamilyGuardNotifications.enabled(this) || (plan.needsLocation && !gps.permitted())) {
            android.os.Handler(mainLooper).post { endSession() }
            return
        }
        runCatching {
            val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val percent = if (scale > 0 && level >= 0) (100L * level / scale).toInt().coerceIn(0, 100) else -1
            val charging = (battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1) in
                setOf(BatteryManager.BATTERY_STATUS_CHARGING, BatteryManager.BATTERY_STATUS_FULL)
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            val network = when {
                caps == null -> Wire.Network.OFFLINE
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Wire.Network.WIFI
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> Wire.Network.MOBILE
                else -> Wire.Network.OTHER
            }
            val fix = if (plan.needsLocation) gps.capture() else null
            val point = fix?.let { Wire.Point(it.latitudeE7, it.longitudeE7, it.accuracyCm, it.capturedAtMillis) }
            val sample = manager.familyGuard.observe(id, point, percent, charging, network,
                System.currentTimeMillis()) ?: return
            if (sample.event != Wire.Event.NONE) FamilyGuardNotifications.notice(this, "本机",
                FamilyGuardRepository.eventText(sample.event, sample.label), "own")
            plan.recipients.forEach { (relation, mask) ->
                if (!manager.familyGuard.canSend(id, relation, System.currentTimeMillis())) return@forEach
                val sent = runCatching { manager.sendFamilyGuardSample(relation, Wire.select(sample, mask)) }
                manager.familyGuard.report(relation, if (sent.isSuccess) "已收到对方签名回执"
                    else "未确认送达 · 检查对方是否开启接收及连接")
            }
        }.onFailure { manager.familyGuard.failure("采样或共享未完成，下次将重试") }
    }

    private fun endSession() {
        if (ending) return
        ending = true
        val plan = manager.familyGuard.end() // immediately disables all further sampling/sends
        task?.cancel(true)
        if (plan == null || !lease) { stopSelf(); return }
        worker.execute {
            val now = System.currentTimeMillis()
            val stop = Wire.Sample(plan.id, now, now, 0)
            plan.recipients.keys.forEach { relation ->
                runCatching { manager.sendFamilyGuardSample(relation, stop, stopped = true) }
            }
            android.os.Handler(mainLooper).post { stopSelf() }
        }
        // Even when networking stalls, stop the foreground lease within a bounded window.
        android.os.Handler(mainLooper).postDelayed({ stopSelf() }, 20_000)
    }
    override fun onDestroy() {
        manager.familyGuard.end()
        task?.cancel(true)
        worker.shutdownNow()
        if (lease) S1Runtime.detachFamilyForeground()
        stopForeground(STOP_FOREGROUND_REMOVE)
        running = false
        super.onDestroy()
    }
    companion object {
        @Volatile internal var running = false
            private set
        const val STOP = "io.github.tigaotg.openkinguard.STOP_FAMILY_GUARD"
        fun start(context: Context) = context.startForegroundService(Intent(context, FamilyGuardService::class.java))
        fun stop(context: Context) = context.startService(Intent(context, FamilyGuardService::class.java).setAction(STOP))
    }
}
