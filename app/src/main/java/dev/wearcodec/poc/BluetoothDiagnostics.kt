package dev.wearcodec.poc

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothCodecConfig
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build

internal fun BluetoothCodecConfig.label(): String = extendedCodecType?.let {
    "${it.codecName} (ID 0x${it.codecId.toULong().toString(16)})"
} ?: "Unknown extended type ($this)"

internal class BluetoothDiagnostics(private val context: Context, private val cdm: CompanionAccess) {
    val adapter: BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter

    fun devices(profile: BluetoothA2dp?) = checkNotNull(profile) { "A2DP proxy unavailable" }.connectedDevices

    fun target(profile: BluetoothA2dp?, selected: String?): BluetoothDevice {
        val connected = devices(profile)
        return checkNotNull(connected.find { it.address == selected } ?: connected.singleOrNull().takeIf { selected == null }) {
            if (connected.isEmpty()) "No connected A2DP device" else "Select a connected headset"
        }
    }

    private fun field(name: String, read: () -> String): String =
        probe(name, read).getOrElse { it.message.orEmpty() }

    fun describe(profile: BluetoothA2dp?, selected: String?, proxyState: String): String {
        val connected = probe("A2DP connected devices") {
            check(Permissions.connect(context)) { "Grant Nearby devices (BLUETOOTH_CONNECT)" }
            devices(profile)
        }
        val devices = connected.getOrNull().orEmpty()
        val target = devices.find { it.address == selected } ?: devices.singleOrNull().takeIf { selected == null }
        val reason = connected.exceptionOrNull()?.message ?: when {
            devices.isEmpty() -> "No connected A2DP device"
            else -> "Select a connected headset"
        }
        val status = if (profile != null && target != null)
            probe("Reflection getCodecStatus") { ExperimentalA2dp.status(profile, target) } else null
        val unavailable = status?.exceptionOrNull()?.message ?: reason
        val codec = status?.getOrNull()
        fun capabilities(list: List<BluetoothCodecConfig>?) =
            list?.joinToString("\n") { it.label() }?.ifEmpty { "Empty list from stack" } ?: unavailable

        return buildString {
            appendLine("Android ${Build.VERSION.RELEASE} / API ${Build.VERSION.SDK_INT}\n${Build.MODEL} · ${Build.DISPLAY}")
            appendLine("\nPermissions\n${Permissions.describe(context)}")
            appendLine("\nBluetooth\n" + field("Bluetooth state") {
                when (adapter?.state) {
                    null -> "Adapter unavailable"
                    BluetoothAdapter.STATE_ON -> "On"
                    BluetoothAdapter.STATE_OFF -> "Off"
                    BluetoothAdapter.STATE_TURNING_ON -> "Turning on"
                    BluetoothAdapter.STATE_TURNING_OFF -> "Turning off"
                    else -> "Unknown state"
                }
            })
            appendLine("\nConnected devices\n" + (connected.getOrNull()?.joinToString("\n") {
                it.name ?: "Unnamed headset"
            }?.ifEmpty { "None" } ?: reason))
            appendLine("\nA2DP\n$proxyState")
            if (target != null && profile != null) {
                appendLine(field("A2DP SDK") {
                    "Selected: ${target.name ?: "unnamed"}\nConnected=${profile.getConnectionState(target) == BluetoothProfile.STATE_CONNECTED}, playing=${profile.isA2dpPlaying(target)}"
                })
            }
            appendLine("\nCompanion association\n" + field("CDM myAssociations") { cdm.status(target) })
            appendLine("\nCurrent codec\n" + (codec?.codecConfig?.label() ?: if (codec != null) "Stack returned no current config" else unavailable))
            appendLine("\nSelectable for headset\n" + capabilities(codec?.codecsSelectableCapabilities))
            appendLine("\nLocal codec capabilities\n" + capabilities(codec?.codecsLocalCapabilities))
            append("\nPlatform codec types (SDK)\n" + field("SDK getSupportedCodecTypes") {
                checkNotNull(profile) { proxyState }.supportedCodecTypes.joinToString { it.codecName }.ifEmpty { "Empty list from stack" }
            })
        }.also { LogBook.info("SDK + CDM + reflection refresh\n$it\ncodecStatus=$codec") }
    }
}
