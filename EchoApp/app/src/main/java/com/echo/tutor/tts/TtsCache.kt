package com.echo.tutor.tts

import java.io.File

/**
 * 合成缓存。
 *
 * 这不是优化项，是必需项：「听示范」和「重播」是这个 App 最高频的两个动作。
 * 不缓存的话，云端每次重播都要等 1 秒首包 + 重复计费；
 * 本地每次重播都要重新跑一遍 VITS（原来就是这样）。
 *
 * 用文件系统而不是内存：一个会话几十句，内存不划算，跨进程重启也还在。
 */
class TtsCache(root: File, private val maxBytes: Long = 50L * 1024 * 1024) {

    private val dir = File(root, "tts").apply { mkdirs() }

    fun key(voiceId: String, text: String, speed: Float): String =
        sha1("$voiceId|$text|${"%.2f".format(speed)}")

    fun get(key: String): Clip? {
        val f = File(dir, key)
        val clip = ClipCodec.read(f) ?: return null
        // 触碰一下，让 LRU 淘汰时把它排到后面
        runCatching { f.setLastModified(System.currentTimeMillis()) }
        return clip
    }

    fun put(key: String, clip: Clip) {
        if (clip.isEmpty) return
        runCatching {
            ClipCodec.write(File(dir, key), clip)
            trim()
        }
    }

    fun clear() {
        runCatching { dir.listFiles()?.forEach { it.delete() } }
    }

    fun sizeBytes(): Long =
        runCatching { dir.listFiles()?.sumOf { it.length() } ?: 0L }.getOrDefault(0L)

    private fun trim() {
        val files = dir.listFiles() ?: return
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= maxBytes) break
            val len = f.length()
            if (f.delete()) total -= len
        }
    }

    private fun sha1(s: String): String {
        val md = java.security.MessageDigest.getInstance("SHA-1")
        val bytes = md.digest(s.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) sb.append("%02x".format(b))
        return sb.toString()
    }
}
