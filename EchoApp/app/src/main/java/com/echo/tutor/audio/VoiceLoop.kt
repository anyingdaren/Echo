package com.echo.tutor.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.k2fsa.sherpa.onnx.Vad
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * 连续收音，**不自动断句**。
 *
 * 它只干两件事：
 * 1. 判断用户"开口了没有"，把过程中的音频每 1.2 秒丢出去做一次预览识别——气泡里边说边长字；
 * 2. 等上层调用 [requestSubmit]（用户点「说完了」），才把这一整段交给 [onUtterance]。
 *
 * 为什么不再靠静音断句：练口语的人说到一半停下来想词，停一秒都算短的。
 * 出口只有两个：用户点「说完了」，或者 60 秒硬上限（防忘了点）。
 *
 * v0.9.5 起开口判定换成 **Silero VAD**（模型概率，不是能量）：
 * - 能量阈值看不见低能量起音/鼻音，还会把开头 200ms 剪掉——"eight A.M." 塌成 "ai" 的根子；
 * - 行业对照（OpenAI Realtime prefix_padding=300 / NVIDIA speech_pad=300 / GetStream 300）：
 *   开口前补 **300ms 预滚**，开口后留 **300ms 尾垫**，最短语音 250ms，阈值 0.5，窗口 512；
 * - 各家 silence_duration 是用来自动断句的，我们手动提交，所以**不设自动收尾**。
 *
 * [vad] 为 null（资产缺失/初始化失败）时回退旧能量门控，不新增崩溃路径。
 */
class VoiceLoop(
    private val onLevel: (Float) -> Unit,
    private val onPartial: (FloatArray) -> Unit,
    private val onUtterance: (FloatArray) -> Unit,
    /** 开口 / 停口。UI 用它显示"正在听…" */
    private val onSpeech: (Boolean) -> Unit = {},
    /** 点了「说完了」，但其实没录到有效声音 */
    private val onEmpty: () -> Unit = {},
    /** Silero VAD。null = 回退能量门控。引擎加载完成后由上层注入 */
    @Volatile
    var vad: Vad? = null,
) {

    companion object {
        const val SAMPLE_RATE = 16000
        private const val BLOCK = 1600              // 100ms
        private const val START_BLOCKS = 2          // 能量回退档：连续 200ms 才算开口
        private const val MAX_SECONDS = 60          // 单段硬上限，到点强制交一次
        private const val MIN_SECONDS = 0.25f       // 各家 min_speech_duration 共识 250ms
        private const val NOISE_CALIB = 3           // 能量回退档：前 300ms 估底噪
        private const val PREVIEW_EVERY_MS = 1200L  // 预览识别的最小间隔
        private const val PREVIEW_GROWTH = SAMPLE_RATE * 2 / 5  // 至少多出 0.4 秒才值得再识别
        private const val TAIL_PAD = SAMPLE_RATE * 3 / 10       // 300ms 尾垫（NVIDIA speech_pad 同值）
        private const val PRE_ROLL = SAMPLE_RATE * 3 / 10       // 300ms 预滚（OpenAI prefix_padding 同值）
        private const val VAD_WINDOW = 512          // Silero 只训过 512/1024/1536，别改
        private const val VAD_THRESHOLD = 0.5f      // Silero 官方默认；低于 0.3 会被音乐/空调触发
        private const val ONSET_WINDOWS = 2         // 连续 2 窗（64ms）概率过阈才认定开口
    }

    private var job: Job? = null
    private var record: AudioRecord? = null

    @Volatile
    private var paused = false

    @Volatile
    private var level = 0f

    /** 用户点了「说完了」。只置个标记，真正取音频在录音线程里做，避免两个线程抢同一块缓冲 */
    @Volatile
    private var submitRequested = false

    // 下面这些只由录音协程读写
    private var acc = FloatArray(SAMPLE_RATE * 8)
    private var accSize = 0
    private var inSpeech = false
    private var hotBlocks = 0
    private var lastVoiceAt = 0
    private var lastPreviewAt = 0L
    private var lastPreviewSize = 0
    private var threshold = 0.012f

    /** 最近 300ms 的滚动缓冲：认定开口时垫回段首，把被判定延迟吃掉的起音还回来 */
    private val pre = FloatArray(PRE_ROLL)

    /** 512 窗的跨块拼接余量 */
    private var carry = FloatArray(VAD_WINDOW)
    private var carrySize = 0

    val amplitude: Float get() = level

    val isRunning: Boolean get() = job != null

    /** 老师说话时暂停收音，否则会把喇叭里的声音当成用户说的话 */
    fun setPaused(p: Boolean) {
        paused = p
        if (p) level = 0f
    }

    /** 界面上点了「说完了」：把当前这一整段交出去 */
    fun requestSubmit() {
        if (job != null) submitRequested = true
    }

    @SuppressLint("MissingPermission")
    fun start(scope: CoroutineScope) {
        if (job != null) return

        resetBuffer()
        paused = false

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val bufSize = max(minBuf * 2, SAMPLE_RATE)

        val rec = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufSize
        )
        record = rec
        runCatching { rec.startRecording() }

        job = scope.launch(Dispatchers.IO) {
            val buf = ShortArray(BLOCK)

            var noiseSum = 0.0
            var noiseCount = 0
            var floor = 0.012f

            while (isActive) {
                val n = rec.read(buf, 0, buf.size)
                if (n <= 0) continue

                val rms = rms(buf, n)
                level = rms

                if (paused) {
                    if (inSpeech) {
                        resetBuffer()
                        onSpeech(false)
                    }
                    submitRequested = false
                    onLevel(0f)
                    continue
                }

                // ---- 用户点了「说完了」：把这一整段交出去 ----
                if (submitRequested) {
                    submitRequested = false
                    emitUtterance(if (vad != null) 0.01f else max(0.012f, floor * 2.5f))
                    continue
                }

                if (vad != null) {
                    feedVad(buf, n)
                } else {
                    // ---- 回退档：自适应能量门控（v0.8.1 的老逻辑） ----
                    if (noiseCount < NOISE_CALIB) {
                        noiseSum += rms
                        noiseCount++
                        floor = (noiseSum / noiseCount).toFloat().coerceAtLeast(0.004f)
                        onLevel(rms)
                        continue
                    }
                    val speechTh = max(0.012f, floor * 2.5f)
                    val quietTh = max(0.008f, floor * 1.4f)
                    threshold = speechTh
                    onLevel(rms)

                    if (!inSpeech) {
                        if (rms > speechTh) {
                            hotBlocks++
                            if (hotBlocks >= START_BLOCKS) {
                                inSpeech = true
                                hotBlocks = 0
                                accSize = 0
                                lastVoiceAt = 0
                                lastPreviewAt = System.currentTimeMillis()
                                lastPreviewSize = 0
                                onSpeech(true)
                            }
                        } else {
                            hotBlocks = 0
                        }
                        continue
                    }
                    append(buf, n)
                    if (rms >= quietTh) lastVoiceAt = accSize
                }

                onLevel(rms)

                // ---- 正在说话：一直累积，静音也留着（内部停顿是句子的一部分） ----
                val seconds = accSize.toFloat() / SAMPLE_RATE
                val now = System.currentTimeMillis()

                // 每 1.2 秒把"到目前为止这一整段"丢出去做一次预览识别。
                // 整段重识别而不是拼接增量：拼接会漏词、重复词，读起来像结巴。
                if (inSpeech &&
                    now - lastPreviewAt >= PREVIEW_EVERY_MS &&
                    seconds >= 0.8f &&
                    accSize - lastPreviewSize >= PREVIEW_GROWTH
                ) {
                    lastPreviewAt = now
                    lastPreviewSize = accSize
                    val take = min(accSize, SAMPLE_RATE * 6) // 只在最近 6 秒上算，控制耗时
                    val snap = FloatArray(take)
                    System.arraycopy(acc, accSize - take, snap, 0, take)
                    onPartial(snap)
                }

                // 60 秒硬上限：这是保护，不是断句
                if (seconds >= MAX_SECONDS) {
                    emitUtterance(if (vad != null) 0.01f else threshold)
                }
            }
        }
    }

    /** Silero 档：按 512 窗喂模型，用概率判开口/有声，预滚 300ms 垫回起音 */
    private fun feedVad(buf: ShortArray, n: Int) {
        val v = vad ?: return
        // 拼到 carry，凑满 512 就喂一窗
        var off = 0
        while (off < n) {
            val take = min(VAD_WINDOW - carrySize, n - off)
            for (i in 0 until take) carry[carrySize + i] = buf[off + i] / 32768f
            carrySize += take
            off += take
            if (carrySize < VAD_WINDOW) continue

            val win = carry.copyOf()
            carrySize = 0
            val p = runCatching { v.compute(win) }.getOrDefault(0f)
            val detected = p >= VAD_THRESHOLD

            // 预滚环：永远保留最近 300ms
            System.arraycopy(pre, VAD_WINDOW, pre, 0, PRE_ROLL - VAD_WINDOW)
            System.arraycopy(win, 0, pre, PRE_ROLL - VAD_WINDOW, VAD_WINDOW)

            if (!inSpeech) {
                if (detected) {
                    hotBlocks++
                    if (hotBlocks >= ONSET_WINDOWS) {
                        inSpeech = true
                        hotBlocks = 0
                        // 起音还回来：段首 = 最近 300ms（含当前窗）
                        accSize = 0
                        append(pre, PRE_ROLL)
                        lastVoiceAt = accSize
                        lastPreviewAt = System.currentTimeMillis()
                        lastPreviewSize = 0
                        onSpeech(true)
                    }
                } else {
                    hotBlocks = 0
                }
                continue
            }

            append(win, VAD_WINDOW)
            if (detected) lastVoiceAt = accSize
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        record?.let {
            runCatching { it.stop() }
            runCatching { it.release() }
        }
        record = null
        level = 0f
        submitRequested = false
        resetBuffer()
    }

    /** 把累积的这一段交出去。只在录音线程里调用 */
    private fun emitUtterance(th: Float) {
        // 只切掉尾部静音，中间停顿时留下的空白保留：那是句子的一部分
        val end = if (lastVoiceAt > 0) min(accSize, lastVoiceAt + TAIL_PAD) else accSize
        val size = end
        val out = FloatArray(size)
        if (size > 0) System.arraycopy(acc, 0, out, 0, size)

        val hadSpeech = inSpeech
        resetBuffer()
        if (hadSpeech) onSpeech(false)

        if (size < (SAMPLE_RATE * MIN_SECONDS).toInt()) {
            onEmpty()
            return
        }
        if (peak(out) < th * 0.8f) {
            onEmpty()
            return
        }
        onUtterance(out)
    }

    private fun resetBuffer() {
        accSize = 0
        inSpeech = false
        hotBlocks = 0
        lastVoiceAt = 0
        lastPreviewSize = 0
        submitRequested = false
        carrySize = 0
        pre.fill(0f)
        runCatching { vad?.reset() }
    }

    private fun append(buf: ShortArray, n: Int) {
        val need = accSize + n
        if (need > acc.size) acc = acc.copyOf(max(acc.size * 2, need))
        for (i in 0 until n) {
            acc[accSize + i] = buf[i] / 32768f
        }
        accSize = need
    }

    private fun append(a: FloatArray, n: Int) {
        val need = accSize + n
        if (need > acc.size) acc = acc.copyOf(max(acc.size * 2, need))
        System.arraycopy(a, 0, acc, accSize, n)
        accSize = need
    }

    private fun rms(buf: ShortArray, n: Int): Float {
        var sum = 0.0
        for (i in 0 until n) {
            val v = buf[i] / 32768.0
            sum += v * v
        }
        return sqrt(sum / n).toFloat()
    }

    private fun peak(a: FloatArray): Float {
        var p = 0f
        var i = 0
        while (i < a.size) {
            val v = abs(a[i])
            if (v > p) p = v
            i += 16
        }
        return p
    }
}
