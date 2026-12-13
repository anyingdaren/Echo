package com.echo.tutor.asr

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import java.io.File

/**
 * SenseVoice 离线识别封装。
 *
 * 选它的唯一理由：中英日韩粤可【混说】。
 * 用户卡壳蹦中文（"我不会"）是常态，纯英文模型会直接失效。
 *
 * ⚠️ 如果你用的 sherpa-onnx.aar 版本 API 不一致，改动只会集中在本文件。
 * 见 README「版本适配」一节。
 */
class AsrEngine(
    modelDir: File,
    threads: Int = 4,
) {
    private val recognizer: OfflineRecognizer

    val modelPath: String = File(modelDir, "model.int8.onnx").absolutePath

    init {
        require(File(modelPath).exists()) { "缺少识别模型：$modelPath" }
        val tokens = File(modelDir, "tokens.txt").absolutePath
        require(File(tokens).exists()) { "缺少 tokens.txt：$tokens" }

        val config = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
            modelConfig = OfflineModelConfig(
                senseVoice = OfflineSenseVoiceModelConfig(
                    model = modelPath,
                    language = "auto",
                    useInverseTextNormalization = true,
                ),
                tokens = tokens,
                numThreads = threads,
                debug = false,
                provider = "cpu",
            ),
            decodingMethod = "greedy_search",
        )
        recognizer = OfflineRecognizer(config = config)
    }

    /**
     * 整段识别。samples 需为 16 kHz、单声道、[-1, 1]。
     * 返回识别出的文本（可能为空）。
     *
     * v0.9.5：喂模型前后各垫 300ms 静音。sherpa-onnx 官方在端点垫静音是既定做法；
     * CTC 非自回归模型在极短片段上首尾没有余量会塌缩（"eight A.M." → "ai"），
     * 垫静音给它一个可预测的边界。300ms 与 OpenAI prefix_padding / NVIDIA speech_pad 同值。
     */
    fun transcribe(samples: FloatArray, sampleRate: Int = 16000): String {
        if (samples.isEmpty()) return ""
        val pad = sampleRate * 3 / 10
        val padded = FloatArray(pad + samples.size + pad)
        System.arraycopy(samples, 0, padded, pad, samples.size)
        val stream = recognizer.createStream()
        return try {
            stream.acceptWaveform(padded, sampleRate)
            recognizer.decode(stream)
            recognizer.getResult(stream).text.trim()
        } finally {
            runCatching { stream.release() }
        }
    }

    fun release() {
        runCatching { recognizer.release() }
    }
}
