package com.echo.tutor.tts

import android.content.Context
import com.echo.tutor.core.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** 一个可选音色的静态描述，设置页直接渲染它 */
data class VoiceOption(
    val id: String,
    val label: String,
    val hint: String,
    val offline: Boolean,
    val male: Boolean,
    /** 需要下载才能用（本地男声） */
    val downloadable: Boolean = false,
    /** 每个字的估算花费，0 表示免费 */
    val costPerChar: Double = 0.0,
)

/**
 * 音色统一入口。v0.8.3 起**只有两个本地音色**：内置女声、需下载的本地男声。
 *
 * 为什么把云端的 Stella / Tide 删掉：那一路每句话都要联网 + 计费，
 * 而它换来的"更自然"在跟读场景里几乎听不出来——真正需要的是**每句立刻能出声**。
 * 现在整条链路零联网（除了老师批改本身）。
 *
 * 设计要点：**只有一个本地引擎是活的**。切换音色时先 release 旧的再建新的，
 * 否则两个 63 MB 的 VITS 常驻内存，中低端机很可能被系统杀掉。
 *
 * 降级链（TTS 挂了绝不能让整轮对话卡住）：
 *   男声未下载 -> 内置女声 -> 放弃（调用方退回不播放）
 */
class VoiceManager(
    private val ctx: Context,
) {

    val store = VoiceStore(ctx)

    private val cache = TtsCache(ctx.cacheDir)
    private val bundledPiper = File(ctx.filesDir, "models/piper")

    private var engine: TtsEngine? = null
    private var engineKey: String? = null

    fun options(): List<VoiceOption> = OPTIONS

    fun isReady(id: String): Boolean {
        val n = nameOf(id) ?: return false
        return n == LESSAC || store.isDownloaded(n)
    }

    fun downloadedBytes(id: String): Long {
        val n = nameOf(id) ?: return 0L
        return if (n == LESSAC) 0L else store.sizeOf(n)
    }

    fun deleteDownload(id: String) {
        val n = nameOf(id) ?: return
        if (n == LESSAC) return // 内置的不能删
        if (engineKey == n) {
            engine?.release()
            engine = null
            engineKey = null
        }
        store.delete(n)
    }

    suspend fun download(id: String, onProgress: (Int) -> Unit): Boolean {
        val n = nameOf(id) ?: return false
        val spec = DOWNLOADABLE[n] ?: return false
        return store.download(n, spec.repo, spec.remoteModel, onProgress)
    }

    fun espeakDir(): File = store.espeakDir()

    /**
     * 合成。返回 null 表示本地音色都试过了不行（没模型），调用方静默跳过播放。
     */
    suspend fun synth(s: Settings, text: String, speed: Float): Clip? {
        if (text.isBlank()) return null
        for (id in fallbackChain(s.voiceId)) {
            val clip = runCatching { localSynth(id, text, speed) }.getOrNull()
            if (clip != null && !clip.isEmpty) return clip
        }
        return null
    }

    /** 试听：固定用选中的音色，不走降级链，失败就是失败 */
    suspend fun preview(s: Settings, text: String, speed: Float): Clip? {
        val n = nameOf(s.voiceId) ?: return null
        return runCatching { localSynth(n, text, speed) }.getOrNull()
    }

    private fun fallbackChain(desired: String): List<String> {
        val n = nameOf(desired) ?: LESSAC
        return if (n == LESSAC) listOf(LESSAC) else listOf(n, LESSAC)
    }

    private suspend fun localSynth(name: String, text: String, speed: Float): Clip? {
        if (name != LESSAC && !store.isDownloaded(name)) return null
        val key = cache.key("local:$name", text, speed)
        cache.get(key)?.let { return it }

        val clip = withContext(Dispatchers.Default) {
            val e = ensureEngine(name) ?: return@withContext null
            // 本地 Piper 的语速是合成参数（比播放端变速质量好），所以 playbackSpeed 固定 1
            val (samples, sr) = e.synthesize(text, 0, speed)
            if (samples.isEmpty()) null else Clip(samples, sr, 1f)
        } ?: return null

        cache.put(key, clip)
        return clip
    }

    private fun ensureEngine(name: String): TtsEngine? {
        if (engineKey == name) engine?.let { return it }
        engine?.release()
        engine = null
        engineKey = null

        val dir = if (name == LESSAC) bundledPiper else store.dirFor(name)
        val espeak = if (name == LESSAC) File(dir, "espeak-ng-data") else store.espeakDir()
        if (!File(dir, "model.onnx").exists() || !espeak.exists()) return null

        val e = TtsEngine(dir, espeakDir = espeak)
        engine = e
        engineKey = name
        return e
    }

    fun cacheBytes(): Long = cache.sizeBytes()

    fun clearCache() = cache.clear()

    fun release() {
        engine?.release()
        engine = null
        engineKey = null
    }

    /** 取本地模型名。旧数据里的 cloud:* 在这里一次性映射到本地，不会静默没声音 */
    private fun nameOf(id: String): String? {
        val n = normalize(id).removePrefix("local:")
        return n.ifBlank { null }
    }

    companion object {
        const val LESSAC = "lessac"
        const val RYAN = "ryan"

        private data class DlSpec(val repo: String, val remoteModel: String)

        private val DOWNLOADABLE = mapOf(
            RYAN to DlSpec(
                repo = "csukuangfj/vits-piper-en_US-ryan-medium",
                remoteModel = "en_US-ryan-medium.onnx",
            )
        )

        val OPTIONS: List<VoiceOption> = listOf(
            VoiceOption(
                id = "local:$LESSAC",
                label = "女声 · 离线",
                hint = "内置 · 无需网络 · 语速最自然",
                offline = true,
                male = false,
            ),
            VoiceOption(
                id = "local:$RYAN",
                label = "男声 · 离线",
                hint = "需下载 60 MB · 之后完全离线",
                offline = true,
                male = true,
                downloadable = true,
            ),
        )

        /**
         * 旧数据库 / 旧设置里可能还存着云端音色。
         * 这里统一折到本地，保证升级后不会出现"选了但没声音"。
         */
        fun normalize(id: String): String = when (id) {
            "cloud:stella" -> "local:$LESSAC"
            "cloud:tide" -> "local:$RYAN"
            else -> if (id.startsWith("local:") && id.length > 6) id else "local:$LESSAC"
        }

        fun labelOf(id: String): String =
            OPTIONS.firstOrNull { it.id == normalize(id) }?.label ?: "女声 · 离线"
    }
}
