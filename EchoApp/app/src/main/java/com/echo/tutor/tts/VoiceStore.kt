package com.echo.tutor.tts

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 可下载音色的存放与拉取。
 *
 * 只下 model.onnx 和 tokens.txt —— **espeak-ng-data（355 个文件 / 18 MB）是共用的**，
 * 它只是音素化词典，跟音色无关。所以第二个音色只多 60 MB，不是 78 MB。
 */
class VoiceStore(ctx: Context) {

    private val root = File(ctx.filesDir, "voices").apply { mkdirs() }
    private val bundled = File(ctx.filesDir, "models/piper")

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /** 内置那份，所有 Piper 音色共用 */
    fun espeakDir(): File = File(bundled, "espeak-ng-data")

    fun dirFor(voiceId: String): File = File(root, voiceId).apply { mkdirs() }

    fun isDownloaded(voiceId: String): Boolean {
        val d = dirFor(voiceId)
        return File(d, "model.onnx").let { it.exists() && it.length() > 1_000_000 } &&
            File(d, "tokens.txt").exists()
    }

    fun sizeOf(voiceId: String): Long =
        runCatching {
            dirFor(voiceId).listFiles()?.sumOf { it.length() } ?: 0L
        }.getOrDefault(0L)

    fun delete(voiceId: String) {
        runCatching { dirFor(voiceId).deleteRecursively() }
    }

    /**
     * 断点续传拉取。返回 true 表示两个文件都齐了。
     * 失败重试 3 次，仍然失败就返回 false，调用方自动退回 built-in 音色。
     */
    suspend fun download(
        voiceId: String,
        repo: String,
        remoteModel: String,
        onProgress: (Int) -> Unit,
    ): Boolean = withContext(Dispatchers.IO) {
        val dir = dirFor(voiceId)
        val model = File(dir, "model.onnx")
        val tokens = File(dir, "tokens.txt")
        val base = "https://hf-mirror.com/$repo/resolve/main/"

        // tokens.txt 很小，先拉它
        if (!tokens.exists() || tokens.length() < 100) {
            val ok = retry { fetch("${base}tokens.txt", tokens, "tokens.txt", null) }
            if (!ok) return@withContext false
        }

        if (!(model.exists() && model.length() > 1_000_000)) {
            val ok = retry { fetch("${base}$remoteModel", model, remoteModel, onProgress) }
            if (!ok) return@withContext false
        }

        onProgress(100)
        isDownloaded(voiceId)
    }

    private suspend fun retry(times: Int = 3, block: suspend () -> Boolean): Boolean {
        repeat(times) { i ->
            if (block()) return true
            if (i < times - 1) kotlinx.coroutines.delay(800L * (i + 1))
        }
        return false
    }

    private fun fetch(
        url: String,
        dest: File,
        remoteName: String,
        onProgress: ((Int) -> Unit)?,
    ): Boolean {
        dest.parentFile?.mkdirs()
        val already = if (dest.exists()) dest.length() else 0L
        val part = File(dest.parentFile, "$remoteName.part")

        // 上次中断留下的 .part 也算已下载的部分
        val have = maxOf(already, if (part.exists()) part.length() else 0L)
        val startFrom = if (already > 1_000_000) 0L else have

        val req = Request.Builder()
            .url(url)
            .apply { if (startFrom > 0) addHeader("Range", "bytes=$startFrom-") }
            .build()

        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return false
            val body = resp.body ?: return false

            val append = resp.code == 206 && startFrom > 0
            val total = parseTotal(resp.header("Content-Range"))
                ?: (body.contentLength() + if (append) startFrom else 0L)

            val target = if (append) part else dest
            if (!append && part.exists()) part.delete()
            if (!append && dest.exists() && startFrom == 0L) dest.delete()

            val out = java.io.FileOutputStream(target, append)
            out.use { fos ->
                val buf = ByteArray(64 * 1024)
                var written = if (append) startFrom else 0L
                var lastPct = -1
                while (true) {
                    val n = body.source().read(buf)
                    if (n <= 0) break
                    fos.write(buf, 0, n)
                    written += n
                    if (total > 0 && onProgress != null) {
                        val pct = (written * 100 / total).toInt().coerceIn(0, 99)
                        if (pct != lastPct) {
                            lastPct = pct
                            onProgress(pct)
                        }
                    }
                }
                fos.flush()
            }

            if (append) {
                // 合并到正式文件
                if (dest.exists()) dest.delete()
                part.renameTo(dest)
            }

            if (total > 0) {
                val got = dest.length()
                if (got < total * 98 / 100) return false
            }
            return true
        }
    }

    /** "bytes 123-456/789" -> 789 */
    private fun parseTotal(contentRange: String?): Long? {
        if (contentRange.isNullOrBlank()) return null
        val slash = contentRange.lastIndexOf('/')
        if (slash < 0) return null
        return contentRange.substring(slash + 1).trim().toLongOrNull()
    }
}
