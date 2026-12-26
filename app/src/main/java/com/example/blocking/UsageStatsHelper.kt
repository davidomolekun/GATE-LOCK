package com.example.blocking

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.example.data.InstalledAppUiModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object UsageStatsHelper {

    fun todayDateKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun startOfTodayMillis(): Long {
        return Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun queryTodayUsageMinutes(context: Context): Map<String, Int> {
        if (!PermissionHelper.hasUsageAccess(context)) return emptyMap()
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val start = startOfTodayMillis()
        val end = System.currentTimeMillis()
        val usageMap = mutableMapOf<String, Long>()

        // Prefer accurate event-based foreground tracking with queryUsageStats fallback
        try {
            val events = usm.queryEvents(start, end)
            val event = UsageEvents.Event()
            val lastForegroundStart = mutableMapOf<String, Long>()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                val pkg = event.packageName ?: continue
                when (event.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> {
                        lastForegroundStart[pkg] = event.timeStamp
                    }
                    UsageEvents.Event.ACTIVITY_PAUSED,
                    UsageEvents.Event.ACTIVITY_STOPPED -> {
                        val startedAt = lastForegroundStart.remove(pkg)
                        if (startedAt != null && event.timeStamp > startedAt) {
                            usageMap[pkg] = (usageMap[pkg] ?: 0L) + (event.timeStamp - startedAt)
                        }
                    }
                }
            }
            // Account for currently open app
            for ((pkg, startedAt) in lastForegroundStart) {
                if (end > startedAt) {
                    usageMap[pkg] = (usageMap[pkg] ?: 0L) + (end - startedAt)
                }
            }
        } catch (_: Exception) {
            // Fall back to queryUsageStats below
        }

        if (usageMap.isEmpty()) {
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end)
            stats?.forEach { stat ->
                if (stat.totalTimeInForeground > 0L) {
                    usageMap[stat.packageName] = maxOf(
                        usageMap[stat.packageName] ?: 0L,
                        stat.totalTimeInForeground
                    )
                }
            }
        }

        return usageMap.mapValues { (_, millis) ->
            (millis / 60_000L).toInt().coerceAtLeast(0)
        }
    }

    fun getCurrentForegroundPackage(context: Context): String? {
        if (!PermissionHelper.hasUsageAccess(context)) return null
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val end = System.currentTimeMillis()
        val start = end - 10_000L
        var latestPackage: String? = null
        var latestTimestamp = 0L

        try {
            val events = usm.queryEvents(start, end)
            val event = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED &&
                    event.timeStamp >= latestTimestamp
                ) {
                    latestTimestamp = event.timeStamp
                    latestPackage = event.packageName
                }
            }
        } catch (_: Exception) {
            // Fallback below
        }

        if (latestPackage != null) return latestPackage

        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, end - 60_000L, end)
        return stats?.maxByOrNull { it.lastTimeUsed }?.packageName
    }

    fun queryLaunchableUserApps(context: Context): List<InstalledAppUiModel> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
        val selfPkg = context.packageName

        return resolveInfos
            .mapNotNull { info ->
                val activityInfo = info.activityInfo ?: return@mapNotNull null
                val pkg = activityInfo.packageName ?: return@mapNotNull null
                if (pkg == selfPkg || pkg == "com.android.settings") return@mapNotNull null
                val label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifBlank { pkg }
                val icon = try {
                    info.loadIcon(pm)
                } catch (_: Exception) {
                    null
                }
                InstalledAppUiModel(
                    packageName = pkg,
                    appName = label,
                    icon = icon
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.appName.lowercase(Locale.US) }
    }
}
