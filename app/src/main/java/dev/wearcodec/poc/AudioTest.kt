package dev.wearcodec.poc

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

internal class AudioTest {
    private val handler = Handler(Looper.getMainLooper())
    private var track: AudioTrack? = null

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        track?.release()
        track = null
    }

    fun play(report: (String) -> Unit, logCodec: () -> Unit) {
        stop()
        val rate = 24000
        val pcm = ShortArray(rate * 6) { i ->
            val frame = i % rate
            val gain = (min(frame, rate * 3 / 4 - frame).coerceIn(0, 240) / 240.0)
            (2300 * gain * sin(2 * PI * 440 * i / rate)).toInt().toShort()
        }
        val audio = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size * 2).build()
        track = audio
        check(audio.write(pcm, 0, pcm.size) == pcm.size) { "AudioTrack could not buffer the test tone" }
        audio.play()
        report("Media tone started · 6 s")
        for (ms in listOf(300L, 2000L, 5000L)) handler.postDelayed({
            probe("AudioTrack route") {
                val routed = if (Build.VERSION.SDK_INT >= 36) audio.routedDevices else listOfNotNull(audio.routedDevice)
                val output = routed.joinToString { route ->
                    val type = when (route.type) {
                        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth A2DP"
                        AudioDeviceInfo.TYPE_BLE_HEADSET -> "Bluetooth LE headset"
                        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "watch speaker"
                        else -> "output type ${route.type}"
                    }
                    "$type (route ${route.id})"
                }.ifEmpty { "route unavailable" }
                val result = "Tone +${ms}ms · $output\nplaying=${audio.playState == AudioTrack.PLAYSTATE_PLAYING}, frames=${audio.playbackHeadPosition}, session=${audio.audioSessionId}"
                report(result)
                logCodec()
            }.onFailure { report(it.message.orEmpty()) }
        }, ms)
        handler.postDelayed({
            stop()
            report("Tone finished. Record what you heard in the earbuds.")
        }, 6200)
    }
}
