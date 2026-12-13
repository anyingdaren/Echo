package com.echo.tutor.tts

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 一段可播放的音频。四种音色（本地两种 / 云端两种）都统一成这个，
 * Player 不需要知道声音是从哪来的。
 */
class Clip(
    val samples: FloatArray,
    val sampleRate: Int,
    /**
     * 播放时该用的倍速。1f = 合成阶段已经把语速烘进去了（本地 Piper 走这条）。
     * 云端 TTS 没有语速参数，只能给 0.9 这种值让播放端变速不变调。
     */
    val playbackSpeed: Float = 1f,
) {
    val isEmpty: Boolean get() = samples.isEmpty()

    fun withSpeed(speed: Float) = Clip(samples, sampleRate, speed)
}

object ClipCodec {

    /** 云端返回的是 24 kHz 单声道 16-bit WAV，这里解成 Float32 */
    fun decodeWav(bytes: ByteArray): Clip? {
        if (bytes.size < 44) return null
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (bytes[0] != 'R'.code.toByte() || bytes[1] != 'I'.code.toByte()) return null

        var channels = 1
        var bitsPerSample = 16
        var sampleRate = 24000

        // 顺序扫 chunk，别假设头就是 44 字节
        var pos = 12
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4, Charsets.US_ASCII)
            val size = bb.getInt(pos + 4)
            if (size < 0) return null
            val body = pos + 8
            when (id) {
                "fmt " -> {
                    if (body + 16 > bytes.size) return null
                    channels = bb.getShort(body + 2).toInt()
                    sampleRate = bb.getInt(body + 4)
                    bitsPerSample = bb.getShort(body + 14).toInt()
                }
                "data" -> {
                    val len = minOf(size, bytes.size - body)
                    if (len <= 0) return null
                    val pcm = FloatArray(len / 2)
                    var i = 0
                    var p = body
                    while (p + 1 < body + len) {
                        val s = ((bytes[p + 1].toInt() shl 8) or (bytes[p].toInt() and 0xFF)).toShort()
                        pcm[i++] = s / 32768f
                        p += 2
                    }
                    // 立体声只取左声道：每帧取第一个样本
                    val mono = if (channels > 1) {
                        val out = FloatArray(pcm.size / channels)
                        for (k in out.indices) out[k] = pcm[k * channels]
                        out
                    } else {
                        pcm.copyOf(i)
                    }
                    val sr = if (bitsPerSample == 16 && sampleRate > 0) sampleRate else 24000
                    return Clip(mono, sr)
                }
            }
            pos = body + size + (size and 1)
        }
        return null
    }

    /** 缓存文件格式：magic(4) + sampleRate(4) + speed(4) + count(4) + float[count] */
    fun write(file: File, clip: Clip) {
        val buf = ByteBuffer.allocate(16 + clip.samples.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(0x4543484F) // "ECHO"
        buf.putInt(clip.sampleRate)
        buf.putFloat(clip.playbackSpeed)
        buf.putInt(clip.samples.size)
        for (s in clip.samples) buf.putFloat(s)
        file.writeBytes(buf.array())
    }

    fun read(file: File): Clip? {
        if (!file.exists() || file.length() < 16) return null
        return runCatching {
            val bb = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
            if (bb.int != 0x4543484F) return null
            val sr = bb.int
            val speed = bb.float
            val n = bb.int
            if (n <= 0 || n > 50_000_000) return null
            val samples = FloatArray(n)
            for (i in 0 until n) samples[i] = bb.float
            Clip(samples, sr, speed)
        }.getOrNull()
    }
}
