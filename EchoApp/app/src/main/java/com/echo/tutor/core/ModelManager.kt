package com.echo.tutor.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext

/**
 * 首次启动把 assets/models 解压到私有目录。
 *
 * 为什么必须解压：sherpa-onnx 的 JNI 只接受【文件路径】，
 * 不能从 AssetManager 的压缩流读取（会把整个模型读进内存，慢且可能 OOM）。
 *
 * 三个关键点：
 * 1. 用 .ready 标记文件判断完成，不能用「目录非空」——中断会产生半截文件
 * 2. 每个文件写完 fsync()，否则断电会损坏
 * 3. MODEL_VERSION 变更才会重新解压（改了 assets 内容必须递增）
 */
object ModelManager {

    /** 改 assets/models 内容后必须递增（v0.9.5 加入 silero_vad.onnx） */
    const val MODEL_VERSION = "2"

    private const val ASSET_ROOT = "models"

    fun dir(ctx: Context): File = File(ctx.filesDir, "models")

    private fun stamp(ctx: Context): File = File(dir(ctx), ".ready")

    fun isReady(ctx: Context): Boolean {
        val s = stamp(ctx)
        if (!s.exists()) return false
        return runCatching { s.readText().trim() == MODEL_VERSION }.getOrDefault(false)
    }

    /** 探测 assets 里有没有真的放模型（检查关键文件，而不是"目录非空"） */
    fun hasBundledModels(ctx: Context): Boolean = runCatching {
        val list = ctx.assets.list("$ASSET_ROOT/sensevoice")
        list?.contains("model.int8.onnx") == true
    }.getOrDefault(false)

    private fun walk(ctx: Context, path: String, out: MutableList<String>) {
        // 显式标注类型：assets.list() 可空，直接 ?: return 后的 smart cast
        // 在某些 Kotlin 版本上会让 for 循环的 iterator() 解析变得暧昧
        val children: Array<String> = ctx.assets.list(path) ?: return
        if (children.isEmpty()) {
            out.add(path)
            return
        }
        for (c in children) walk(ctx, "$path/$c", out)
    }

    suspend fun ensure(
        ctx: Context,
        onProgress: (percent: Int, label: String) -> Unit,
    ) = withContext(Dispatchers.IO) {
        if (isReady(ctx)) {
            onProgress(100, "模型已就绪")
            return@withContext
        }

        val target = dir(ctx)
        target.mkdirs()

        val all = mutableListOf<String>()
        walk(ctx, ASSET_ROOT, all)
        if (all.isEmpty()) error("APK 里没有找到模型文件，请先按 README 放入 assets/models")

        // 进度按「字节」算，不按文件个数。
        // 否则 228 MB 的 model.int8.onnx 只占 1/360，用户会盯着 0% 干等一分钟。
        //
        // 大文件（noCompress 的那两个 onnx）能用 openFd 拿到准确大小 -> 走字节进度，占 0~90%；
        // espeak-ng-data 那 355 个小文件拿不到大小 -> 退化成按个数，占 90~100%。
        val big = ArrayList<String>()
        val small = ArrayList<String>()
        for (rel in all) {
            if (runCatching { ctx.assets.openFd(rel).length }.isSuccess) big.add(rel) else small.add(rel)
        }
        val bigTotal = big.sumOf { runCatching { ctx.assets.openFd(it).length }.getOrDefault(0L) }
            .coerceAtLeast(1L)

        var copied = 0L
        var smallDone = 0

        for (rel in big + small) {
            coroutineContext.ensureActive()
            val relName = rel.removePrefix("$ASSET_ROOT/")
            val out = File(target, relName)
            out.parentFile?.mkdirs()

            ctx.assets.open(rel).use { input ->
                FileOutputStream(out).use { output ->
                    val buf = ByteArray(1 shl 20) // 1 MB
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        copied += n
                        val pct = if (rel in big) {
                            (copied * 90 / bigTotal).toInt()
                        } else {
                            (90 + (smallDone + 1) * 10 / small.size.coerceAtLeast(1)).toInt()
                        }
                        onProgress(pct.coerceIn(0, 99), relName)
                    }
                    output.flush()
                    output.fd.sync()
                }
            }

            if (rel !in big) smallDone++
        }

        stamp(ctx).writeText(MODEL_VERSION)
        onProgress(100, "模型已就绪")
    }


    fun clear(ctx: Context) {
        runCatching { dir(ctx).deleteRecursively() }
    }
}
