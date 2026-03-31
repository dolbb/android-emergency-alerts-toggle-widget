package com.dolbb.emergencyalertswidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.provider.Settings
import android.widget.RemoteViews

class EmergencyAlertsWidget : AppWidgetProvider() {

    companion object {
        const val ACTION_TOGGLE = "com.dolbb.emergencyalertswidget.ACTION_TOGGLE"
        const val KEY_ENABLED = "alerts_enabled"
        private const val PREFS = "widget_state"
        private const val KEY_TOKEN = "toggle_token"

        private fun getOrCreateToken(context: Context): String {
            val prefs = prefs(context)
            return prefs.getString(KEY_TOKEN, null) ?: java.util.UUID.randomUUID().toString()
                .also { prefs.edit().putString(KEY_TOKEN, it).apply() }
        }

        fun prefs(context: Context): SharedPreferences =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        fun isAlertsEnabled(context: Context): Boolean =
            prefs(context).getBoolean(KEY_ENABLED, true)

        fun refreshAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, EmergencyAlertsWidget::class.java))
            ids.forEach { id -> mgr.updateAppWidget(id, buildViews(context, id)) }
        }

        fun buildViews(context: Context, appWidgetId: Int): RemoteViews {
            val enabled = isAlertsEnabled(context)
            val views = RemoteViews(context.packageName, R.layout.widget_layout)
            views.setImageViewResource(
                R.id.widget_icon,
                if (enabled) R.drawable.ic_alert_on else R.drawable.ic_alert_off
            )

            val toggleIntent = Intent(context, EmergencyAlertsWidget::class.java).apply {
                action = ACTION_TOGGLE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                putExtra("token", getOrCreateToken(context))
            }
            views.setOnClickPendingIntent(
                R.id.widget_root,
                PendingIntent.getBroadcast(
                    context, appWidgetId, toggleIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            return views
        }

        fun openEmergencyAlertSettings(context: Context) {
            // Confirmed working on S24 Ultra / One UI 6.1 (not exported, but launchable)
            try {
                context.startActivity(Intent().apply {
                    component = ComponentName(
                        "com.google.android.cellbroadcastreceiver",
                        "com.android.cellbroadcastreceiver.CellBroadcastSettings"
                    )
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                })
                return
            } catch (_: Exception) {}

            // Exported list launcher — accessibility service navigates to settings from here
            val listLauncher = Intent().apply {
                component = ComponentName(
                    "com.google.android.cellbroadcastreceiver",
                    "com.android.cellbroadcastreceiver.CellBroadcastListLauncherActivity"
                )
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            if (listLauncher.resolveActivity(context.packageManager) != null) {
                context.startActivity(listLauncher)
                return
            }

            // Last resort
            context.startActivity(Intent(Settings.ACTION_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            })
        }

        /** Opens directly to our accessibility service's toggle page. */
        fun openAccessibilitySettings(context: Context) {
            // Android 13+ supports a direct deep-link to a specific service's page
            try {
                context.startActivity(Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS").apply {
                    putExtra(
                        "extra_accessibility_service_component_name",
                        "${context.packageName}/${AlertsAccessibilityService::class.java.name}"
                    )
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                })
            } catch (_: Exception) {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                })
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_TOGGLE) { super.onReceive(context, intent); return }

        // Reject broadcasts not originating from our own PendingIntent
        if (intent.getStringExtra("token") != getOrCreateToken(context)) return

        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return

        if (!AlertsAccessibilityService.isEnabled(context)) {
            // Guide user to enable the service — don't toggle state yet
            openAccessibilitySettings(context)
            return
        }

        val newState = !isAlertsEnabled(context)
        prefs(context).edit()
            .putBoolean(KEY_ENABLED, newState)
            .putBoolean(AlertsAccessibilityService.KEY_PENDING, true)
            .apply()

        AppWidgetManager.getInstance(context).updateAppWidget(id, buildViews(context, id))
        openEmergencyAlertSettings(context)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { id -> appWidgetManager.updateAppWidget(id, buildViews(context, id)) }
    }
}
