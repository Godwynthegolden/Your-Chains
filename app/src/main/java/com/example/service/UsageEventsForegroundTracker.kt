package com.example.service

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.view.inputmethod.InputMethodManager

/**
 * Stateful foreground app resolver backed by UsageStatsManager.queryEvents().
 *
 * Unlike short 10-second event queries that go blind once an app stays open for >10s,
 * this tracker seeds from a 2-hour lookback window on first poll (or after reset) and
 * advances incrementally from the last processed event timestamp, tracking RESUMED vs
 * PAUSED/STOPPED transitions while ignoring transient SystemUI and IME packages.
 */
class UsageEventsForegroundTracker(
    private val context: Context
) {
    companion object {
        private const val INITIAL_LOOKBACK_MS = 6L * 3_600_000L // 6 hours
        private const val INCREMENTAL_OVERLAP_MS = 1_500L
        private const val IME_CACHE_TTL_MS = 30_000L

        val TRANSIENT_SYSTEM_PACKAGES = setOf(
            "com.android.systemui",
            "android",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.lbe.security.miui",
            "com.miui.packageinstaller"
        )
    }

    private val lock = Any()
    private var lastQueriedEpochMs: Long = 0L
    private var currentForegroundPackage: String? = null
    private var lastResumedClassName: String? = null
    private var lastResumedTimestampMs: Long = 0L

    private var cachedImePackages: Set<String> = emptySet()
    private var lastImeFetchMs: Long = 0L

    fun reset() = synchronized(lock) {
        lastQueriedEpochMs = 0L
        currentForegroundPackage = null
        lastResumedClassName = null
        lastResumedTimestampMs = 0L
    }

    fun isIgnoredTransientPackage(packageName: String, nowEpochMs: Long = System.currentTimeMillis()): Boolean {
        if (packageName in TRANSIENT_SYSTEM_PACKAGES) return true
        val imes = getCachedImePackages(nowEpochMs)
        return packageName in imes
    }

    private fun getCachedImePackages(nowEpochMs: Long): Set<String> {
        if (nowEpochMs - lastImeFetchMs < IME_CACHE_TTL_MS && cachedImePackages.isNotEmpty()) {
            return cachedImePackages
        }
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        val loaded = runCatching {
            imm?.enabledInputMethodList?.map { it.packageName }?.toSet().orEmpty()
        }.getOrDefault(emptySet())
        cachedImePackages = loaded
        lastImeFetchMs = nowEpochMs
        return loaded
    }

    /**
     * Queries UsageStatsManager incrementally and returns the currently active foreground package,
     * or null if Usage Access is unavailable or no foreground app can be determined.
     */
    fun pollCurrentForegroundPackage(nowEpochMs: Long = System.currentTimeMillis()): String? = synchronized(lock) {
        if (!PermissionHealthChecker.isUsageAccessGranted(context)) return null
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null

        val queryStart = if (lastQueriedEpochMs == 0L || nowEpochMs < lastQueriedEpochMs) {
            (nowEpochMs - INITIAL_LOOKBACK_MS).coerceAtLeast(0L)
        } else {
            (lastQueriedEpochMs - INCREMENTAL_OVERLAP_MS).coerceAtLeast(0L)
        }

        val events = runCatching { usm.queryEvents(queryStart, nowEpochMs) }.getOrNull()
            ?: return currentForegroundPackage

        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            applyUsageEventLocked(
                eventType = event.eventType,
                packageName = pkg,
                timestampMs = event.timeStamp,
                nowEpochMs = nowEpochMs,
                className = event.className
            )
        }
        lastQueriedEpochMs = nowEpochMs
        return currentForegroundPackage
    }

    /**
     * Applies a single UsageEvents transition. Exposed internally for deterministic unit testing.
     */
    internal fun applyUsageEvent(
        eventType: Int,
        packageName: String,
        timestampMs: Long,
        nowEpochMs: Long = timestampMs,
        className: String? = null
    ): String? = synchronized(lock) {
        applyUsageEventLocked(eventType, packageName, timestampMs, nowEpochMs, className)
        currentForegroundPackage
    }

    private fun applyUsageEventLocked(
        eventType: Int,
        packageName: String,
        timestampMs: Long,
        nowEpochMs: Long,
        className: String? = null
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            eventType == UsageEvents.Event.SCREEN_NON_INTERACTIVE
        ) {
            if (timestampMs >= lastResumedTimestampMs) {
                currentForegroundPackage = null
                lastResumedClassName = null
            }
            return
        }

        if (isIgnoredTransientPackage(packageName, nowEpochMs)) return

        val isResumed = eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
            @Suppress("DEPRECATION") (eventType == UsageEvents.Event.MOVE_TO_FOREGROUND)
        val isPausedOrStopped = eventType == UsageEvents.Event.ACTIVITY_PAUSED ||
            eventType == UsageEvents.Event.ACTIVITY_STOPPED ||
            @Suppress("DEPRECATION") (eventType == UsageEvents.Event.MOVE_TO_BACKGROUND)

        when {
            isResumed -> {
                if (timestampMs >= lastResumedTimestampMs) {
                    currentForegroundPackage = packageName
                    lastResumedClassName = className
                    lastResumedTimestampMs = timestampMs
                }
            }

            isPausedOrStopped -> {
                if (currentForegroundPackage == packageName && timestampMs > lastResumedTimestampMs) {
                    val matchesActiveActivity =
                        lastResumedClassName == null || className == null || className == lastResumedClassName
                    // Only clear if the pause/stop matches the currently resumed activity and occurred strictly after resume
                    // (prevents SplashActivity -> MainActivity transitions within the same app from clearing foreground)
                    if (matchesActiveActivity && (timestampMs - lastResumedTimestampMs > 200L)) {
                        currentForegroundPackage = null
                        lastResumedClassName = null
                    }
                }
            }
        }
    }
}
