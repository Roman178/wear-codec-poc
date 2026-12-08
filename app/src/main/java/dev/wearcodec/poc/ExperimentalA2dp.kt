package dev.wearcodec.poc

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothCodecConfig
import android.bluetooth.BluetoothCodecStatus
import android.bluetooth.BluetoothDevice

/** Ordinary reflection only. ART visibility and service-side checks stay in force. */
internal object ExperimentalA2dp {
    fun status(profile: BluetoothA2dp, device: BluetoothDevice): BluetoothCodecStatus {
        val method = BluetoothA2dp::class.java.getMethod("getCodecStatus", BluetoothDevice::class.java)
        return checkNotNull(method.invoke(profile, device) as BluetoothCodecStatus?) {
            "getCodecStatus returned null (proxy, profile or negotiation unavailable)"
        }
    }

    fun prefer(profile: BluetoothA2dp, device: BluetoothDevice, config: BluetoothCodecConfig) {
        LogBook.info("Reflection setCodecConfigPreference(selected device, $config)")
        BluetoothA2dp::class.java.getMethod("setCodecConfigPreference",
            BluetoothDevice::class.java, BluetoothCodecConfig::class.java).invoke(profile, device, config)
    }

    fun optional(profile: BluetoothA2dp, device: BluetoothDevice, enabled: Boolean) {
        val method = if (enabled) "enableOptionalCodecs" else "disableOptionalCodecs"
        LogBook.info("Reflection $method(selected device), session only")
        BluetoothA2dp::class.java.getMethod(method, BluetoothDevice::class.java).invoke(profile, device)
    }
}
