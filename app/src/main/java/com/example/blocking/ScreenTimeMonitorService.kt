package com.example.blocking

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
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.GateLockDatabase
import com.example.data.PreferencesManager
import com.example.data.UnlockMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ScreenTimeMonitorService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorJob: Job? = null
    private var lastInterceptedPkg: String? = null
    private var lastInterceptedAtMillis: Long = 0L

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildMonitorNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        startPollingLoop()
        return START_STICKY
    }

    private fun startPollingLoop() {
        if (monitorJob?.isActive == true) return
        val dao = GateLockDatabase.getInstance(applicationContext).appUsageDao()
        val prefs = PreferencesManager(applicationContext)
        var cycle = 0

        monitorJob = serviceScope.launch {
            while (isActive) {
                try {
                    if (PermissionHelper.hasUsageAccess(applicationContext)) {
                        val now = System.currentTimeMillis()
                        val cachedRules = dao.getAllOnce()

                        // Refresh daily usage stats every ~15 seconds (10 x 1.5s) to stay battery-efficient
                        if (cycle % 10 == 0) {
                            val usageMap = UsageStatsHelper.queryTodayUsageMinutes(applicationContext)
                            val dateKey = UsageStatsHelper.todayDateKey()
                            val updated = cachedRules.map { rule ->
                                val minutes = usageMap[rule.packageName] ?: rule.usedMinutesToday
                                rule.copy(
                                    usedMinutesToday = minutes,
                                    dateKey = dateKey,
                                    lastUpdatedMillis = now
                                )
                            }
                            if (updated.isNotEmpty()) dao.upsertAll(updated)
                        }
                        cycle++

                        val foregroundPkg = UsageStatsHelper.getCurrentForegroundPackage(applicationContext)
                        if (foregroundPkg != null && foregroundPkg != packageName) {
                            val matchedRule = cachedRules.firstOrNull { it.packageName == foregroundPkg }
                            val hasAnyActiveLock = cachedRules.any { rule ->
                                val graceOver = rule.graceUntilMillis <= now
                                val hardLocked = rule.locked && (rule.lockedUntilMillis == 0L || rule.lockedUntilMillis > now)
                                val limitHit = rule.trackingEnabled && rule.usedMinutesToday >= rule.dailyLimitMinutes
                                graceOver && (hardLocked || limitHit)
                            }
                            val antiBypassActive = hasAnyActiveLock && prefs.isAntiBypassActiveNow()

                            val isTargetBlocked = if (matchedRule != null) {
                                val graceOver = matchedRule.graceUntilMillis <= now
                                val hardLocked = matchedRule.locked &&
                                    (matchedRule.lockedUntilMillis == 0L || matchedRule.lockedUntilMillis > now)
                                val limitHit = matchedRule.trackingEnabled &&
                                    matchedRule.usedMinutesToday >= matchedRule.dailyLimitMinutes
                                graceOver && (hardLocked || limitHit)
                            } else {
                                false
                            }

                            val isSettingsBypass = antiBypassActive && foregroundPkg == "com.android.settings"

                            if (isTargetBlocked || isSettingsBypass) {
                                val cooldownPassed = (foregroundPkg != lastInterceptedPkg) ||
                                    (now - lastInterceptedAtMillis > 2500L)
                                if (cooldownPassed) {
                                    lastInterceptedPkg = foregroundPkg
                                    lastInterceptedAtMillis = now
                                    launchLockOverlay(
                                        targetPackage = foregroundPkg,
                                        appName = if (isSettingsBypass) "Android Settings (Anti-Bypass)" else matchedRule?.appName ?: foregroundPkg,
                                        usedMinutes = matchedRule?.usedMinutesToday ?: 0,
                                        unlockMode = if (isSettingsBypass) UnlockMode.TIME_LOCK else UnlockMode.fromRaw(matchedRule?.unlockMode),
                                        lockedUntilMillis = matchedRule?.lockedUntilMillis ?: 0L,
                                        isAntiBypass = isSettingsBypass
                                    )
                                }
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Keep monitoring loop alive cleanly
                }
                delay(1500L)
            }
        }
    }

    private fun launchLockOverlay(
        targetPackage: String,
        appName: String,
        usedMinutes: Int,
        unlockMode: UnlockMode,
        lockedUntilMillis: Long,
        isAntiBypass: Boolean
    ) {
        val overlayIntent = Intent(this, LockOverlayActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(LockOverlayActivity.EXTRA_PACKAGE_NAME, targetPackage)
            putExtra(LockOverlayActivity.EXTRA_APP_NAME, appName)
            putExtra(LockOverlayActivity.EXTRA_USED_MINUTES, usedMinutes)
            putExtra(LockOverlayActivity.EXTRA_UNLOCK_MODE, unlockMode.name)
            putExtra(LockOverlayActivity.EXTRA_LOCKED_UNTIL, lockedUntilMillis)
            putExtra(LockOverlayActivity.EXTRA_IS_ANTI_BYPASS, isAntiBypass)
        }

        try {
            startActivity(overlayIntent)
        } catch (_: Exception) {
            // Fallback high-priority notification with full-screen intent
        }

        val pendingIntent = PendingIntent.getActivity(
            this,
            targetPackage.hashCode(),
            overlayIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alert = NotificationCompat.Builder(this, LOCK_ALERT_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("$appName is locked")
            .setContentText("Tap to view countdown or request an unlock.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setFullScreenIntent(pendingIntent, true)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(LOCK_ALERT_NOTIFICATION_ID, alert)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val monitorChannel = NotificationChannel(
                MONITOR_CHANNEL_ID,
                getString(R.string.monitor_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.monitor_channel_desc)
            }
            val alertChannel = NotificationChannel(
                LOCK_ALERT_CHANNEL_ID,
                getString(R.string.lock_alert_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.lock_alert_channel_desc)
            }
            nm.createNotificationChannel(monitorChannel)
            nm.createNotificationChannel(alertChannel)
        }
    }

    private fun buildMonitorNotification(): Notification {
        val launchIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, MONITOR_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.monitor_notification_title))
            .setContentText(getString(R.string.monitor_notification_text))
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    override fun onDestroy() {
        monitorJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val MONITOR_CHANNEL_ID = "gatelock_monitor"
        private const val LOCK_ALERT_CHANNEL_ID = "gatelock_alerts"
        private const val NOTIFICATION_ID = 4001
        private const val LOCK_ALERT_NOTIFICATION_ID = 4002
        private const val ACTION_STOP = "com.example.gatelock.STOP_MONITOR"

        fun start(context: Context) {
            val intent = Intent(context, ScreenTimeMonitorService::class.java)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
                // Gracefully skip if background FGS restriction applies
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, ScreenTimeMonitorService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
