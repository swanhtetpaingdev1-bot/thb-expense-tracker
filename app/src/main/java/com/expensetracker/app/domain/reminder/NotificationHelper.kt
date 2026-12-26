package com.expensetracker.app.domain.reminder

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.expensetracker.app.MainActivity
import com.expensetracker.app.R

sealed class NotificationPostResult {
    data object Posted : NotificationPostResult()
    data object PermissionDenied : NotificationPostResult()
    data object NotificationsDisabled : NotificationPostResult()
    data class ChannelBlocked(val channelName: String) : NotificationPostResult()
    data class Failed(val reason: String) : NotificationPostResult()
}

data class NotificationHealthStatus(
    val hasRuntimePermission: Boolean,
    val appNotificationsEnabled: Boolean,
    val dailyChannelEnabled: Boolean,
) {
    val isReady: Boolean
        get() = hasRuntimePermission && appNotificationsEnabled && dailyChannelEnabled

    fun summaryMessage(): String = when {
        !hasRuntimePermission -> "Notification permission is not granted yet."
        !appNotificationsEnabled -> "Notifications are turned off for Money Flow in system settings."
        !dailyChannelEnabled -> "The Daily Logging Reminder category is muted in system settings."
        else -> "Notifications are enabled."
    }
}

object NotificationHelper {
    const val CHANNEL_DAILY_REMINDER = "daily_expense_reminder"
    const val CHANNEL_BUDGET_ALERTS = "budget_threshold_alerts"
    const val CHANNEL_BILL_REMINDERS = "upcoming_bill_and_loan_reminders"

    const val TEST_NOTIFICATION_ID = 9099

    private data class ChannelSpec(
        val id: String,
        val name: String,
        val description: String,
        val importance: Int = NotificationManager.IMPORTANCE_HIGH,
    )

    private val defaultChannels = listOf(
        ChannelSpec(
            id = CHANNEL_DAILY_REMINDER,
            name = "Daily Logging Reminder",
            description = "Gentle nudge if nothing has been logged today",
        ),
        ChannelSpec(
            id = CHANNEL_BUDGET_ALERTS,
            name = "Budget Alerts",
            description = "Notifies at 80% and 100% of a budget period limit",
        ),
        ChannelSpec(
            id = CHANNEL_BILL_REMINDERS,
            name = "Upcoming Bills & Loans",
            description = "Reminders for upcoming recurring bills, subscriptions, and loans",
        ),
    )

    /**
     * Registers all notification channels eagerly at app startup so Android/HyperOS
     * displays every category in App Info immediately and uses high importance by default.
     */
    fun ensureChannelsCreated(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        defaultChannels.forEach { spec ->
            val channel = NotificationChannel(spec.id, spec.name, spec.importance).apply {
                description = spec.description
                enableVibration(true)
                enableLights(true)
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun canPostNotifications(context: Context, channelId: String? = null): Boolean {
        if (!hasNotificationPermission(context)) return false
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        if (channelId != null) {
            ensureChannelsCreated(context)
            val manager = context.getSystemService(NotificationManager::class.java)
            val channel = manager?.getNotificationChannel(channelId)
            if (channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE) {
                return false
            }
        }
        return true
    }

    fun getHealthStatus(context: Context): NotificationHealthStatus {
        ensureChannelsCreated(context)
        val hasPerm = hasNotificationPermission(context)
        val appEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        val manager = context.getSystemService(NotificationManager::class.java)
        val dailyChannel = manager?.getNotificationChannel(CHANNEL_DAILY_REMINDER)
        val dailyEnabled = dailyChannel == null || dailyChannel.importance != NotificationManager.IMPORTANCE_NONE
        return NotificationHealthStatus(
            hasRuntimePermission = hasPerm,
            appNotificationsEnabled = appEnabled,
            dailyChannelEnabled = dailyEnabled,
        )
    }

    fun openAppNotificationSettings(context: Context) {
        val primaryIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            putExtra("app_package", context.packageName)
            putExtra("app_uid", context.applicationInfo.uid)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        val opened = runCatching { context.startActivity(primaryIntent) }.isSuccess
        if (!opened) {
            val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            runCatching { context.startActivity(fallback) }
        }
    }

    fun showNotification(
        context: Context,
        channelId: String,
        channelName: String,
        channelDescription: String,
        notificationId: Int,
        title: String,
        body: String,
    ): NotificationPostResult {
        ensureChannelsCreated(context)

        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager != null && manager.getNotificationChannel(channelId) == null) {
            val customChannel = NotificationChannel(
                channelId,
                channelName,
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = channelDescription
                enableVibration(true)
                enableLights(true)
            }
            manager.createNotificationChannel(customChannel)
        }

        if (!hasNotificationPermission(context)) {
            return NotificationPostResult.PermissionDenied
        }
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            return NotificationPostResult.NotificationsDisabled
        }
        val existingChannel = manager?.getNotificationChannel(channelId)
        if (existingChannel != null && existingChannel.importance == NotificationManager.IMPORTANCE_NONE) {
            return NotificationPostResult.ChannelBlocked(existingChannel.name?.toString() ?: channelName)
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
            NotificationPostResult.Posted
        } catch (se: SecurityException) {
            NotificationPostResult.PermissionDenied
        } catch (e: Exception) {
            NotificationPostResult.Failed(e.localizedMessage ?: e.javaClass.simpleName)
        }
    }

    fun sendTestNotification(context: Context): NotificationPostResult =
        showNotification(
            context = context,
            channelId = CHANNEL_DAILY_REMINDER,
            channelName = "Daily Logging Reminder",
            channelDescription = "Gentle nudge if nothing has been logged today",
            notificationId = TEST_NOTIFICATION_ID,
            title = "Money Flow test notification",
            body = "Notifications are working! Daily nudges, budget alerts, and bill reminders will appear here.",
        )
}
