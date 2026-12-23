package com.expensetracker.app.widget

import android.content.Context
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState

object WidgetUpdater {
    val REFRESH_TOKEN_KEY = longPreferencesKey("refresh_token")

    suspend fun refreshAll(context: Context) {
        runCatching {
            val appContext = context.applicationContext
            val manager = GlanceAppWidgetManager(appContext)
            val glanceIds = manager.getGlanceIds(ExpenseGlanceWidget::class.java)
            val widget = ExpenseGlanceWidget()
            val token = System.nanoTime()
            for (glanceId in glanceIds) {
                updateAppWidgetState(appContext, glanceId) { prefs ->
                    prefs[REFRESH_TOKEN_KEY] = token
                }
                widget.update(appContext, glanceId)
            }
        }
    }
}
