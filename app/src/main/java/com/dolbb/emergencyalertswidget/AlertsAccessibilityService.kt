package com.dolbb.emergencyalertswidget

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class AlertsAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var toggleInProgress = false
    private var retries = 0

    private val triggerRunnable = Runnable { handleSettingsVisible() }
    private val finishRunnable = Runnable { finishToggle() }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        if (!pkg.contains("settings", ignoreCase = true) &&
            pkg != "com.google.android.cellbroadcastreceiver") return

        if (!toggleInProgress) {
            Log.d(TAG, "Event from pkg=$pkg")
            handler.removeCallbacks(triggerRunnable)
            handler.postDelayed(triggerRunnable, 400)
        }
    }

    private fun handleSettingsVisible() {
        val root = rootInActiveWindow ?: return
        val switches = collectCheckable(root)

        val prefs = EmergencyAlertsWidget.prefs(this)
        val hasPending = prefs.getBoolean(KEY_PENDING, false)

        Log.d(TAG, "Found ${switches.size} checkable nodes, pending=$hasPending")

        if (switches.isEmpty()) {
            if (retries++ < 6) handler.postDelayed(triggerRunnable, 300)
            else retries = 0
            return
        }
        retries = 0

        if (hasPending) {
            prefs.edit().putBoolean(KEY_PENDING, false).apply()
            toggleInProgress = true

            val target = prefs.getBoolean(EmergencyAlertsWidget.KEY_ENABLED, true)

            // First pass — click master toggle and any already-visible sub-switches
            switches.forEach { node ->
                if (node.isChecked != target) {
                    (clickableAncestor(node) ?: node).performAction(AccessibilityNodeInfo.ACTION_CLICK)
                }
            }
            Log.d(TAG, "First pass: target=$target switches=${switches.size}")

            // Second pass — after master toggle, sub-switches may have appeared; click any still wrong
            handler.postDelayed({
                val updatedRoot = rootInActiveWindow ?: return@postDelayed
                collectCheckable(updatedRoot).forEach { node ->
                    if (node.isChecked != target) {
                        (clickableAncestor(node) ?: node).performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    }
                }
                Log.d(TAG, "Second pass done")
                handler.postDelayed(finishRunnable, 300)
            }, 250)
        } else {
            syncState(switches)
        }
    }

    private fun finishToggle() {
        val root = rootInActiveWindow
        if (root != null) {
            val switches = collectCheckable(root)
            if (switches.isNotEmpty()) syncState(switches)
        }
        toggleInProgress = false
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    private fun syncState(switches: List<AccessibilityNodeInfo>) {
        val actual = switches.any { it.isChecked }
        Log.d(TAG, "Synced state: enabled=$actual")
        EmergencyAlertsWidget.prefs(this).edit()
            .putBoolean(EmergencyAlertsWidget.KEY_ENABLED, actual)
            .apply()
        EmergencyAlertsWidget.refreshAll(this)
    }

    private fun collectCheckable(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val result = mutableListOf<AccessibilityNodeInfo>()
        fun walk(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 20) return
            if (node.isCheckable) result.add(node)
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                walk(child, depth + 1)
            }
        }
        walk(root, 0)
        return result
    }

    private fun clickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var cur = node.parent; var d = 0
        while (cur != null && d++ < 6) { if (cur.isClickable) return cur; cur = cur.parent }
        return null
    }

    override fun onInterrupt() {
        handler.removeCallbacks(triggerRunnable)
        toggleInProgress = false; retries = 0
    }

    companion object {
        private const val TAG = "AlertsA11yService"
        const val KEY_PENDING = "pending_toggle"

        fun isEnabled(context: android.content.Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val target = "${context.packageName}/${AlertsAccessibilityService::class.java.name}"
            return enabled.split(':').any { it.equals(target, ignoreCase = true) }
        }
    }
}
