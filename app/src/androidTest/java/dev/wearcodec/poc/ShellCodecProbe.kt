package dev.wearcodec.poc

import android.Manifest
import android.app.Activity
import android.app.Instrumentation
import android.app.UiAutomation
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothCodecConfig
import android.bluetooth.BluetoothCodecType
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Invoked only by Android instrumentation, targeted at the debug PoC itself. */
class ShellCodecProbe : Instrumentation() {
    private var action = "read"
    private val transcript = StringBuilder()
    private fun note(s: String) {
        LogBook.info("ADB instrumentation: $s")
        transcript.appendLine(s)
    }

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        action = arguments?.getString("action") ?: "read"
        start()
    }

    override fun onStart() {
        val outcome = probe("ADB instrumentation $action") {
            require(action in setOf("read", "sbc", "aac", "initial", "remember-sbc", "restore-preference")) { "Unsupported operation" }
            val ctx = targetContext
            check(ctx.packageName == "dev.wearcodec.poc") { "Unexpected target package" }
            val privileged = Manifest.permission.BLUETOOTH_PRIVILEGED
            fun granted() = ctx.checkSelfPermission(privileged) == PackageManager.PERMISSION_GRANTED
            note("Action=$action; PRIVILEGED before=${granted()}; CONNECT=${Permissions.connect(ctx)}")
            check(Permissions.connect(ctx)) { "Grant Nearby devices to the PoC first" }
            val automation = checkNotNull(getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)) {
                "Instrumentation could not attach UiAutomation"
            }
            automation.adoptShellPermissionIdentity(privileged)
            try {
                note("PRIVILEGED during instrumentation=${granted()}")
                withProfile(ctx)
            } finally {
                automation.dropShellPermissionIdentity()
                note("PRIVILEGED after drop=${granted()}")
            }
        }
        outcome.onFailure { note(it.message.orEmpty()) }
        val result = Bundle().apply { putString(REPORT_KEY_STREAMRESULT, "\n$transcript") }
        finish(if (outcome.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED, result)
    }

    private fun withProfile(ctx: Context) {
        val adapter = checkNotNull(ctx.getSystemService(BluetoothManager::class.java)?.adapter)
        var profile: BluetoothA2dp? = null
        val ready = CountDownLatch(1)
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(id: Int, proxy: BluetoothProfile) {
                if (id == BluetoothProfile.A2DP) {
                    profile = proxy as BluetoothA2dp
                    ready.countDown()
                }
            }
            override fun onServiceDisconnected(id: Int) {}
        }
        check(adapter.getProfileProxy(ctx, listener, BluetoothProfile.A2DP)) { "getProfileProxy refused" }
        try {
            check(ready.await(8, TimeUnit.SECONDS)) { "A2DP proxy timeout" }
            val p = checkNotNull(profile)
            val device = checkNotNull(p.connectedDevices.singleOrNull()) { "Exactly one connected A2DP headset required" }
            if (action == "remember-sbc" || action == "restore-preference") {
                OptionalCodecPreference.apply(ctx, p, device, action == "restore-preference", ::note)
            } else {
                inspect(ctx, p, device)
            }
        } finally {
            profile?.let { adapter.closeProfileProxy(BluetoothProfile.A2DP, it) }
        }
    }

    private fun inspect(ctx: Context, profile: BluetoothA2dp, device: BluetoothDevice) {
        val before = ExperimentalA2dp.status(profile, device)
        val current = checkNotNull(before.codecConfig) { "No current configuration" }
        note("Before: ${current.label()}; playing=${profile.isA2dpPlaying(device)}")
        note("Selectable: " + before.codecsSelectableCapabilities.joinToString { it.label() })
        LogBook.info("Instrumentation before=$before")
        if (action == "read") return

        val prefs = ctx.getSharedPreferences("codec_probe_baselines", Context.MODE_PRIVATE)
        val key = Build.FINGERPRINT + "/" + device.address
        val saved = prefs.getString(key, null)?.let(::JSONObject)
        val requestedId = when (action) {
            "sbc" -> BluetoothCodecType.CODEC_ID_SBC
            "aac" -> BluetoothCodecType.CODEC_ID_AAC
            else -> checkNotNull(saved) { "No saved shell baseline for this firmware and device" }.getLong("id")
        }
        val type = before.codecsSelectableCapabilities.mapNotNull { it.extendedCodecType }
            .firstOrNull { it.codecId == requestedId } ?: error("Requested type not selectable")
        val builder = BluetoothCodecConfig.Builder().setExtendedCodecType(type)
        val desired = if (action == "initial") {
            val original = checkNotNull(saved)
            builder.setCodecPriority(original.getInt("priority")).setSampleRate(original.getInt("rate"))
                .setBitsPerSample(original.getInt("bits")).setChannelMode(original.getInt("channels"))
                .setCodecSpecific1(original.getLong("s1")).setCodecSpecific2(original.getLong("s2"))
                .setCodecSpecific3(original.getLong("s3")).setCodecSpecific4(original.getLong("s4")).build()
        } else builder.setCodecPriority(BluetoothCodecConfig.CODEC_PRIORITY_HIGHEST).build()

        if (saved == null) {
            val original = JSONObject().apply {
                put("id", checkNotNull(current.extendedCodecType) { "Unidentified original type" }.codecId)
                put("priority", current.codecPriority)
                put("rate", current.sampleRate)
                put("bits", current.bitsPerSample)
                put("channels", current.channelMode)
                put("s1", current.codecSpecific1)
                put("s2", current.codecSpecific2)
                put("s3", current.codecSpecific3)
                put("s4", current.codecSpecific4)
            }
            check(prefs.edit().putString(key, original.toString()).commit()) { "Could not save initial config" }
        }
        ExperimentalA2dp.prefer(profile, device, desired)
        note("Request submitted: ${type.codecName}")
        val start = SystemClock.elapsedRealtime()
        var observed = false
        var finalMatch = false
        for (delay in listOf(350L, 1500L, 4000L, 10000L)) {
            SystemClock.sleep((start + delay - SystemClock.elapsedRealtime()).coerceAtLeast(0))
            check(profile.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED) { "Verification unavailable: disconnected" }
            val actual = checkNotNull(ExperimentalA2dp.status(profile, device).codecConfig)
            finalMatch = if (action == "initial") actual == desired else actual.extendedCodecType?.codecId == requestedId
            val state = when {
                finalMatch && actual.extendedCodecType == current.extendedCodecType -> "Codec unchanged; target present"
                finalMatch -> "Codec changed"
                observed && actual.extendedCodecType == current.extendedCodecType -> "Codec reverted automatically"
                else -> "Requested configuration unconfirmed"
            }
            note("+${SystemClock.elapsedRealtime() - start}ms: ${actual.label()}; $state")
            LogBook.info("Instrumentation after=$actual")
            observed = observed || finalMatch
        }
        check(finalMatch) { "Final readback differs from request" }
        if (action == "initial") prefs.edit().remove(key).commit()
    }
}
