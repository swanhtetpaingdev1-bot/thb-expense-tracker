package com.expensetracker.app.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.expensetracker.app.data.local.entity.CaptureSource
import com.expensetracker.app.data.repository.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Opt-in local Notification Listener Service for Thai banking & wallet alerts.
 *
 * Safeguards:
 * - Strictly disabled until the user enables Notification Auto-Log in Settings AND grants Notification Access.
 * - Ignores own-app notifications, `FLAG_GROUP_SUMMARY`, and `FLAG_ONGOING_EVENT`.
 * - Prefers `EXTRA_BIG_TEXT` over `EXTRA_TEXT` (combined with `EXTRA_TITLE`) so long Thai bank alerts aren't truncated.
 * - Deduplicates rapid re-posts of the same `(packageName, title, text)` in memory before touching Room.
 * - Runs all parsing & Room IO on a lifecycle-bound `SupervisorJob() + Dispatchers.IO` scope cancelled in `onDestroy()`.
 */
class PaymentNotificationListenerService : NotificationListenerService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val recentCacheLock = Any()
    private val recentNotificationTimestamps = LinkedHashMap<String, Long>(64, 0.75f, true)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg == applicationContext.packageName) return

        val notification = sbn.notification ?: return
        val flags = notification.flags
        if ((flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if ((flags and Notification.FLAG_ONGOING_EVENT) != 0) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val bodyText = if (bigText.isNotEmpty()) {
            bigText
        } else {
            extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        }
        val combined = listOf(title, bodyText).filter { it.isNotEmpty() }.distinct().joinToString("\n")
        if (combined.isBlank()) return

        val now = System.currentTimeMillis()
        val dedupKey = "$pkg|$title|$bodyText"
        if (isRapidDuplicate(dedupKey, now)) return

        serviceScope.launch {
            runCatching {
                val container = AppContainer.getInstance(applicationContext)
                val prefs = container.preferencesRepository.current()
                if (!prefs.notificationAutoLogEnabled) return@launch
                if (pkg !in prefs.watchedPackages) return@launch

                container.ensureSeeded()
                container.captureRepository.ingestText(
                    rawText = combined,
                    source = CaptureSource.NOTIFICATION,
                    sourcePackage = pkg,
                    nowMillis = sbn.postTime.takeIf { it > 0L } ?: now,
                )
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun isRapidDuplicate(key: String, nowMillis: Long): Boolean {
        synchronized(recentCacheLock) {
            val prev = recentNotificationTimestamps[key]
            if (prev != null && (nowMillis - prev) < RAPID_DEDUP_WINDOW_MS) {
                return true
            }
            recentNotificationTimestamps[key] = nowMillis
            if (recentNotificationTimestamps.size > MAX_RECENT_ENTRIES) {
                val oldestKey = recentNotificationTimestamps.keys.iterator().next()
                recentNotificationTimestamps.remove(oldestKey)
            }
            return false
        }
    }

    companion object {
        private const val RAPID_DEDUP_WINDOW_MS = 60_000L
        private const val MAX_RECENT_ENTRIES = 64
    }
}
