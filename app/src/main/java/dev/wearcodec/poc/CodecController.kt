package dev.wearcodec.poc

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothCodecConfig
import android.bluetooth.BluetoothCodecType
import android.bluetooth.BluetoothDevice
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

internal enum class Operation { SBC, AAC, DISABLE_OPTIONAL, ENABLE_OPTIONAL, INITIAL_CONFIG }

/** Accessed on one worker thread. A run stays bound to its original profile, device and connection. */
internal class CodecController(private val worker: ScheduledExecutorService) {
    private val initial = mutableMapOf<BluetoothDevice, BluetoothCodecConfig>()
    private var generation = 0
    private var running = false

    fun invalidate() {
        if (running) LogBook.info("Verification unavailable: foreground session or A2DP connection ended")
        generation++
        running = false
        initial.clear()
    }

    fun request(profile: BluetoothA2dp, device: BluetoothDevice, op: Operation,
                stillConnected: () -> Boolean, report: (String) -> Unit) {
        if (running) {
            report("Verification in progress; wait for the final sample")
            return
        }
        check(stillConnected()) { "Selected device disconnected" }
        fun read() = probe("Reflection getCodecStatus") { ExperimentalA2dp.status(profile, device) }
        val before = read().getOrNull()
        val original = before?.codecConfig
        LogBook.info("$op before=$before")
        val firstRequest = !attempted.contains(device)
        if (firstRequest && original != null) initial[device] = original
        val targetId = when (op) {
            Operation.AAC -> BluetoothCodecType.CODEC_ID_AAC
            Operation.SBC, Operation.DISABLE_OPTIONAL -> BluetoothCodecType.CODEC_ID_SBC
            Operation.INITIAL_CONFIG -> initial[device]?.extendedCodecType?.codecId
            Operation.ENABLE_OPTIONAL -> null
        }
        val saved = initial[device]
        val call = probe("Request $op") {
            when (op) {
                Operation.SBC, Operation.AAC -> {
                    val selectable = before?.codecsSelectableCapabilities
                    val type = selectable?.firstOrNull { it.extendedCodecType?.codecId == targetId }?.extendedCodecType
                    require(selectable == null || type != null) { "Requested codec missing from selectable capabilities" }
                    val builder = BluetoothCodecConfig.Builder().setCodecPriority(BluetoothCodecConfig.CODEC_PRIORITY_HIGHEST)
                    if (type != null) {
                        builder.setExtendedCodecType(type)
                    } else {
                        // SDK constants for the two standardized codecs when the read path is blocked.
                        @Suppress("DEPRECATION")
                        builder.setCodecType(if (op == Operation.SBC) BluetoothCodecConfig.SOURCE_CODEC_TYPE_SBC
                                             else BluetoothCodecConfig.SOURCE_CODEC_TYPE_AAC)
                    }
                    ExperimentalA2dp.prefer(profile, device, builder.build())
                }
                Operation.INITIAL_CONFIG -> ExperimentalA2dp.prefer(profile, device,
                    checkNotNull(saved) { "No pre-request configuration in this foreground session" })
                Operation.DISABLE_OPTIONAL -> ExperimentalA2dp.optional(profile, device, false)
                Operation.ENABLE_OPTIONAL -> ExperimentalA2dp.optional(profile, device, true)
            }
        }
        if (call.isFailure) {
            report("Request rejected: ${call.exceptionOrNull()?.message}")
            LogBook.info("$op after rejected call=${read().getOrNull()}")
            return
        }
        attempted.add(device)
        report("Request submitted: $op. Waiting for readback…")
        running = true
        val ticket = ++generation
        val delays = listOf(350L, 1500L, 4000L, 10000L)
        var observedTarget = false
        var departedInitial = false
        val beforeId = original?.extendedCodecType?.codecId
        for (delay in delays) worker.schedule(sample@{
            if (ticket != generation) return@sample
            val connected = probe("A2DP verification connection", stillConnected)
            if (connected.getOrNull() != true) {
                invalidate()
                report("Verification unavailable: ${connected.exceptionOrNull()?.message ?: "selected connection ended"}")
                return@sample
            }
            val after = read()
            val config = after.getOrNull()?.codecConfig
            val id = config?.extendedCodecType?.codecId
            val matched = when (op) {
                Operation.INITIAL_CONFIG -> config != null && config == saved
                Operation.ENABLE_OPTIONAL -> config?.extendedCodecType?.isMandatoryCodec == false
                else -> id != null && id == targetId
            }
            val state = when {
                id == null -> "Verification unavailable: ${after.exceptionOrNull()?.message ?: "no identified codec"}"
                !matched && observedTarget && beforeId == id -> "Codec reverted automatically"
                !matched && observedTarget -> "Stack moved away from requested codec"
                !matched && beforeId == id -> "Codec unchanged; requested outcome unconfirmed"
                !matched -> "Requested outcome unconfirmed; observed ${config.label()}"
                beforeId == null -> "Requested outcome observed; initial codec unavailable"
                beforeId == id && !departedInitial -> "Codec unchanged; requested outcome already present"
                else -> "Codec changed"
            }
            observedTarget = observedTarget || matched
            departedInitial = departedInitial || (beforeId != null && id != null && beforeId != id)
            LogBook.info("$op +${delay}ms after=${after.getOrNull()} result=$state")
            if (delay == delays.last()) running = false
            report("$state\n$op +${delay}ms · ${config?.label() ?: "unknown"}")
        }, delay, TimeUnit.MILLISECONDS)
    }

    private val attempted = mutableSetOf<BluetoothDevice>()

    fun endSession() {
        invalidate()
        attempted.clear()
    }
}
