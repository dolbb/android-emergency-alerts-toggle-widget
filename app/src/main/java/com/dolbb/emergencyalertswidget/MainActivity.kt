package com.dolbb.emergencyalertswidget

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView

class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        findViewById<Button>(R.id.btn_enable_accessibility).setOnClickListener {
            EmergencyAlertsWidget.openAccessibilitySettings(this)
        }
        findViewById<Button>(R.id.btn_open_alerts_settings).setOnClickListener {
            EmergencyAlertsWidget.openEmergencyAlertSettings(this)
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val alertsEnabled = EmergencyAlertsWidget.isAlertsEnabled(this)
        val serviceEnabled = AlertsAccessibilityService.isEnabled(this)

        findViewById<ImageView>(R.id.status_icon).setImageResource(
            if (alertsEnabled) R.drawable.ic_alert_on else R.drawable.ic_alert_off
        )
        findViewById<TextView>(R.id.status_text).text =
            getString(if (alertsEnabled) R.string.status_on else R.string.status_off)

        val setupCard = findViewById<View>(R.id.setup_card)
        val verifyBtn = findViewById<View>(R.id.btn_open_alerts_settings)
        setupCard.visibility = if (serviceEnabled) View.GONE else View.VISIBLE
        verifyBtn.visibility = if (serviceEnabled) View.VISIBLE else View.GONE
    }
}
