package dev.wearcodec.poc

import android.app.Activity
import android.bluetooth.BluetoothDevice
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper

internal class CompanionAccess(private val activity: Activity) {
    private val handler = Handler(Looper.getMainLooper())
    private var request = 0

    private fun manager(): CompanionDeviceManager {
        check(activity.packageManager.hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP)) {
            "Firmware does not advertise companion_device_setup"
        }
        return checkNotNull(activity.getSystemService(CompanionDeviceManager::class.java)) { "CDM service unavailable" }
    }

    fun status(device: BluetoothDevice?): String {
        val list = manager().myAssociations
        if (device == null) return "${list.size} app association(s); no target selected"
        val match = list.any { it.deviceMacAddress?.toString().equals(device.address, ignoreCase = true) }
        return if (match) "Associated with selected headset" else "No association for selected headset"
    }

    fun associate(device: BluetoothDevice, report: (String) -> Unit) {
        val association = AssociationRequest.Builder()
            .addDeviceFilter(BluetoothDeviceFilter.Builder().setAddress(device.address).build())
            .setSingleDevice(true)
            .build()
        val service = manager()
        val ticket = ++request
        var received = false
        var finished = false
        report("CDM request submitted. Waiting for the system dialog…")
        LogBook.info("SDK CDM.associate(singleDevice=true, exact selected A2DP address)")
        service.associate(association, activity.mainExecutor, object : CompanionDeviceManager.Callback() {
            override fun onAssociationPending(intentSender: IntentSender) {
                if (finished || ticket != request || activity.isDestroyed || activity.isFinishing) return
                received = true
                LogBook.info("CDM onAssociationPending; opening system consent")
                probe("CDM consent") {
                    activity.startIntentSenderForResult(intentSender, 20, null, 0, 0, 0)
                }.onFailure { report(it.message.orEmpty()) }
            }

            override fun onAssociationCreated(info: AssociationInfo) {
                if (finished || ticket != request) return
                finished = true
                received = true
                report("CDM created association #${info.id}; refresh checks the selected device")
            }

            override fun onFailure(errorCode: Int, error: CharSequence?) {
                onFailure("system code $errorCode · ${error ?: "no reason supplied"}")
            }

            override fun onFailure(error: CharSequence?) {
                if (finished || ticket != request) return
                finished = true
                received = true
                report("CDM failure: ${error ?: "no reason supplied"}")
            }
        })
        handler.postDelayed({
            if (received || ticket != request || activity.isDestroyed || activity.isFinishing) return@postDelayed
            val message = if (Build.MODEL == "SM-L325F" && Build.VERSION.INCREMENTAL == "L325FXXU3BZJ7")
                "No CDM callback. On this watch build the system log reports: 3p apps are not allowed to create associations on watch."
            else "No CDM callback after 8 s. Capture association diagnostics for the system reason."
            report(message)
        }, 8000)
    }
}
