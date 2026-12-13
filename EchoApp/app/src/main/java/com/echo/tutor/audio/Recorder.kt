package com.echo.tutor.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.sqrt

/**
 * 录音。按住说话，松手结束，返回归一化到 [-1, 1] 的 FloatArray。
 *
 * 音源用 VOICE_RECOGNITION：大多数机型会自带 AEC + 降噪，
 * 这是「外放时 AI 听见自己在说话」这个经典 bug 的第一道防线。
 */
class Recorder {

    companion object {
        const val SAMPLE_RATE = 16000
        const val MAX_SECONDS = 30
    }

    private var job: Job? = null
    private var record: AudioRecord? = null

    // 用可增长的 ShortArray，避免 ArrayList<Short> 的装箱开销
    // @Volatile：写入在 IO 线程，stop() 在 UI 线程读，不加会读到半截数据
    @Volatile
    private var data = ShortArray(SAMPLE_RATE * 6)

    @Volatile
    private var size = 0

    @Volatile
    private var level = 0f

    /** 当前音量（0~1），给波形动画用 */
    val amplitude: Float get() = level

    val isRecording: Boolean get() = job != null

    @SuppressLint("MissingPermission")
    fun start(scope: CoroutineScope) {
        if (job != null) return
        size = 0
        level = 0f

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val bufSize = max(minBuf * 2, SAMPLE_RATE) // 至少 0.5 秒

        val rec = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufSize
        )
        record = rec
        rec.startRecording()

        val maxSamples = SAMPLE_RATE * MAX_SECONDS
        job = scope.launch(Dispatchers.IO) {
            val buf = ShortArray(1600) // 100 ms
            while (isActive) {
                if (size >= maxSamples) break
                val n = rec.read(buf, 0, buf.size)
                if (n > 0) {
                    append(buf, n)
                    level = rms(buf, n)
                }
            }
        }
    }

    /** 结束并返回音频；没有有效语音时返回空数组 */
    fun stop(): FloatArray {
        job?.cancel()
        job = null
        record?.let { r ->
            runCatching { r.stop() }
            runCatching { r.release() }
        }
        record = null
        level = 0f

        val n = size
        val out = FloatArray(n)
        for (i in 0 until n) out[i] = data[i] / 32768f
        size = 0
        return out
    }

    fun cancel() {
        stop()
    }

    private fun append(buf: ShortArray, n: Int) {
        if (size + n > data.size) {
            val newLen = max(data.size * 2, size + n)
            data = data.copyOf(newLen)
        }
        System.arraycopy(buf, 0, data, size, n)
        size += n
    }

    private fun rms(buf: ShortArray, n: Int): Float {
        var sum = 0.0
        for (i in 0 until n) {
            val v = buf[i] / 32768.0
            sum += v * v
        }
        return sqrt(sum / n).toFloat()
    }

    /** 粗略判断这一段里有没有人说话（峰值太小就当作静默） */
    fun isSilent(samples: FloatArray, threshold: Float = 0.012f): Boolean {
        if (samples.isEmpty()) return true
        var peak = 0f
        // 采样检查，避免遍历 48 万个点
        var i = 0
        while (i < samples.size) {
            val a = kotlin.math.abs(samples[i])
            if (a > peak) peak = a
            i += 16
        }
        return peak < threshold
    }
}
