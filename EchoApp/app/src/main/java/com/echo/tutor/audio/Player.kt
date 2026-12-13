package com.echo.tutor.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.min

/**
 * 播放 TTS 生成的 Float32 PCM。
 *
 * 用 AudioTrack 走媒体通道，两个好处：
 * 1. iOS 那种「静音开关一拨就没声」的问题不存在（安卓本来就分媒体音量）
 * 2. 可以随时 stop() 打断，比播放器组件更可控
 */
class Player {

    private var track: AudioTrack? = null
    private var job: Job? = null

    val isPlaying: Boolean get() = job != null

    fun play(
        scope: CoroutineScope,
        samples: FloatArray,
        sampleRate: Int,
        speed: Float = 1f,
        onDone: (() -> Unit)? = null,
    ) {
        stop()
        if (samples.isEmpty()) {
            onDone?.invoke()
            return
        }

        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_FLOAT
        )

        val t = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(maxOf(minBuf, 16384))
            .build()

        track = t
        t.play()

        // 云端音色没有语速参数，只能在这里变速。AudioTrack 从 API 23 起
        // 用 Sonic 做时间伸缩，音高不变（0.85~0.95 听不出来）。
        // 某些设备上对 MODE_STREAM 设置可能抛 IllegalStateException，
        // 那就退回原速播放——绝不因为变速失败让整轮对话崩掉。
        if (speed > 0.05f && kotlin.math.abs(speed - 1f) > 0.02f) {
            runCatching {
                t.playbackParams = android.media.PlaybackParams()
                    .setSpeed(speed)
                    .setPitch(1f)
            }
        }

        job = scope.launch(Dispatchers.IO) {
            var offset = 0
            val chunk = 2048
            var ok = true
            while (isActive && offset < samples.size) {
                val n = min(chunk, samples.size - offset)
                // stop() 可能在任何时刻 release track，write 会抛 IllegalStateException。
                // 不包 try 的话这个异常会顺着 IO 调度器把整个 App 带崩。
                val w = runCatching {
                    t.write(samples, offset, n, AudioTrack.WRITE_BLOCKING)
                }.getOrDefault(-1)
                if (w <= 0) {
                    ok = false
                    break
                }
                offset += w
            }
            if (ok && isActive) {
                // 等最后一个缓冲区播完
                delay(80)
            }
            runCatching { t.stop() }
            runCatching { t.release() }
            if (track === t) track = null
            if (ok) withContext(Dispatchers.Main) { onDone?.invoke() }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        track?.let { t ->
            runCatching { t.pause() }
            runCatching { t.flush() }
            runCatching { t.stop() }
            runCatching { t.release() }
        }
        track = null
    }
}
