package com.echo.tutor.tts

import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File

/**
 * Piper (VITS) 离线合成封装。
 *
 * 为什么不是 Kokoro：有实测报告显示 Kokoro 的 int8 版在部分设备上
 * 反而比 fp32 慢一倍（iPhone 15 上 39s vs 19s）。Piper 更小更稳。
 * 如果以后要换，只需改本文件。
 */
class TtsEngine(
    modelDir: File,
    /**
     * 音素化数据。可下载音色的 model.onnx 是单独目录的，但 espeak-ng-data
     * （355 个文件 / 18 MB）是共用的一份，不重复下载。
     */
    espeakDir: File? = null,
    private val threads: Int = 2,
) {
    private val tts: OfflineTts

    /** Piper medium 系列一般是 22050 */
    val sampleRate: Int
    val numSpeakers: Int

    init {
        val onnx = File(modelDir, "model.onnx")
        val tokens = File(modelDir, "tokens.txt")
        val dataDir = espeakDir ?: File(modelDir, "espeak-ng-data")
        val dictDir = File(modelDir, "dict")

        require(onnx.exists()) { "缺少合成模型：${onnx.absolutePath}" }
        require(tokens.exists()) { "缺少 tokens.txt：${tokens.absolutePath}" }
        require(dataDir.exists()) { "缺少 espeak-ng-data 目录：${dataDir.absolutePath}" }

        val config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = onnx.absolutePath,
                    tokens = tokens.absolutePath,
                    dataDir = dataDir.absolutePath,
                    dictDir = if (dictDir.exists()) dictDir.absolutePath else "",
                    lexicon = "",
                ),
                numThreads = threads,
                debug = false,
                provider = "cpu",
            ),
            maxNumSentences = 1,
        )
        tts = OfflineTts(config = config)
        // 注意：sherpa-onnx 里 sampleRate / numSpeakers 是【函数】不是属性，
        // 写成 tts.sampleRate 会编译不过
        sampleRate = tts.sampleRate()
        numSpeakers = tts.numSpeakers()
    }

    /**
     * 合成一段话。内部按句切分再拼接，避免一次合成太长导致卡顿和打断不灵。
     * @return Float32 PCM（单声道）与采样率
     */
    fun synthesize(text: String, voiceId: Int = 0, speed: Float = 0.95f): Pair<FloatArray, Int> {
        val clean = text.trim()
        if (clean.isEmpty()) return FloatArray(0) to sampleRate

        val sid = voiceId.coerceIn(0, (numSpeakers - 1).coerceAtLeast(0))
        val sentences = splitSentences(clean)
        if (sentences.size <= 1) {
            val audio = tts.generate(clean, sid, speed)
            return audio.samples to audio.sampleRate
        }

        var total = 0
        val parts = ArrayList<FloatArray>(sentences.size)
        var sr = sampleRate
        for (s in sentences) {
            val a = tts.generate(s, sid, speed)
            sr = a.sampleRate
            parts.add(a.samples)
            total += a.samples.size
        }

        val merged = FloatArray(total)
        var p = 0
        for (part in parts) {
            System.arraycopy(part, 0, merged, p, part.size)
            p += part.size
        }
        return merged to sr
    }

    /** 简单按句末标点切分，控制单句长度 */
    private fun splitSentences(text: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        for (ch in text) {
            sb.append(ch)
            val isEnd = ch == '.' || ch == '?' || ch == '!' || ch == '。' || ch == '？' || ch == '！'
            if (isEnd && sb.length >= 20) {
                out.add(sb.toString().trim())
                sb.setLength(0)
            } else if (sb.length > 180) {
                out.add(sb.toString().trim())
                sb.setLength(0)
            }
        }
        if (sb.isNotBlank()) out.add(sb.toString().trim())
        return out.filter { it.isNotEmpty() }
    }

    fun release() {
        runCatching { tts.release() }
    }
}
