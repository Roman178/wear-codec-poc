package dev.wearcodec.poc

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothCodecType
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.os.SystemClock

/** Per-bond preference in the Bluetooth service. The session codec is left to negotiation. */
internal object OptionalCodecPreference {
    // BluetoothA2dp.OPTIONAL_CODECS_PREF_{DISABLED,ENABLED} in the Android System API.
    private const val DISABLED = 0
    private const val ENABLED = 1

    fun apply(ctx: Context, profile: BluetoothA2dp, device: BluetoothDevice, restore: Boolean, note: (String) -> Unit) {
        check(device.bondState == BluetoothDevice.BOND_BONDED) {
            "Pair the connected A2DP headset with the watch first"
        }
        if (!restore) {
            val status = ExperimentalA2dp.status(profile, device)
            val selectable = status.codecsSelectableCapabilities
            note("Before: ${status.codecConfig?.label() ?: "unknown"}")
            note("Selectable: " + selectable.joinToString { it.label() })
            check(selectable.any { it.extendedCodecType?.codecId == BluetoothCodecType.CODEC_ID_SBC }) {
                "SBC is absent from the current selectable codecs; preference unchanged"
            }
        }
        val api = BluetoothA2dp::class.java
        val getter = api.getMethod("isOptionalCodecsEnabled", BluetoothDevice::class.java)
        val setter = api.getMethod("setOptionalCodecsEnabled", BluetoothDevice::class.java, Int::class.javaPrimitiveType)
        fun read(): Int = getter.invoke(profile, device) as Int
        val before = read()
        note("Stored optional-codec preference before=$before (0=disabled, 1=enabled)")
        check(before == DISABLED || before == ENABLED) { "Preference unavailable or unknown; no write attempted" }

        val backups = ctx.getSharedPreferences("original_optional_codec_preferences", Context.MODE_PRIVATE)
        val key = device.address
        val original = backups.getInt(key, -1)
        val desired = if (restore) {
            check(original == DISABLED || original == ENABLED) { "No saved preference for this headset" }
            original
        } else DISABLED

        if (before != desired) {
            if (!restore && original == -1) {
                check(backups.edit().putInt(key, before).commit()) { "Could not save original preference" }
                note("Saved original per-headset preference=$before for restore-preference")
            }
            note("Calling setOptionalCodecsEnabled(selected device, $desired)")
            setter.invoke(profile, device, desired)
        }
        var actual = read()
        val deadline = SystemClock.elapsedRealtime() + 3000
        while (actual != desired && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(150)
            actual = read()
        }
        note("Stored optional-codec preference after=$actual, requested=$desired")
        check(actual == desired) { "Stored preference did not match; inspect the readback before reconnecting" }
        if (restore) check(backups.edit().remove(key).commit()) { "Restored preference; could not clear backup" }
        note("Reconnect the headset and check playback. No session codec request was sent.")
    }
}
