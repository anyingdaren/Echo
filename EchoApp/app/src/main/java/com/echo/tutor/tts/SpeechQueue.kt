package com.echo.tutor.tts

import com.echo.tutor.audio.Player
import com.echo.tutor.core.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * 按句合成播放队列。
 *
 * 流式文字是一段一段来的，如果等整段说完再合成，用户要盯着文字干等 1~2 秒才听到声音。
 * 这里的做法是"文字到一句就送一句去合成"，合成和播放都在后台排队，
 * 于是第一句的声音几乎和文字同时出现，后面的句子跟在后面播。
 *
 * 三代同堂的打断语义：
 * - [begin] 开启新一轮，之前排队的全丢掉
 * - [cancel] 立刻停声
 * - generation 号防止上一轮的协程在被打断后又把声音放出来
 */
class SpeechQueue(
    private val scope: CoroutineScope,
    private val player: Player,
    private val voices: VoiceManager,
    private val settings: () -> Settings,
) {

    @Volatile
    private var ch = Channel<String>(Channel.UNLIMITED)

    private var consumer: Job? = null

    @Volatile
    private var gen = 0

    /** 正在出声（含合成中），UI 用它决定要不要显示"老师正在说" */
    @Volatile
    var speaking: Boolean = false
        private set

    /** 一句话开始播放时回调（主线程不保证） */
    var onSentence: ((String) -> Unit)? = null

    /** 整轮播完（或被取消）时回调 */
    var onDrained: (() -> Unit)? = null

    fun begin() {
        cancelInternal(fireDrained = false)
        val myGen = gen
        val myCh = ch
        consumer = scope.launch {
            speaking = false
            for (sentence in myCh) {
                if (myGen != gen) break
                val text = sentence.trim()
                if (text.isEmpty()) continue
                speaking = true
                onSentence?.invoke(text)
                val s = settings()
                val clip = runCatching { voices.synth(s, text, s.voiceSpeed) }.getOrNull()
                if (clip != null && !clip.isEmpty) {
                    playAndWait(clip)
                }
                if (myGen != gen) break
            }
            speaking = false
            if (myGen == gen) onDrained?.invoke()
        }
    }

    fun enqueue(sentence: String) {
        if (sentence.isBlank()) return
        ch.trySend(sentence)
    }

    /** 告诉队列"不会再有新句子了"。播完剩下的就回调 onDrained */
    fun finish() {
        ch.close()
    }

    fun cancel() {
        cancelInternal(fireDrained = true)
    }

    private fun cancelInternal(fireDrained: Boolean) {
        gen++
        runCatching { ch.close() }
        ch = Channel(Channel.UNLIMITED)
        consumer?.cancel()
        consumer = null
        player.stop()
        val wasSpeaking = speaking
        speaking = false
        if (fireDrained && wasSpeaking) onDrained?.invoke()
    }

    private fun release() {
        cancelInternal(fireDrained = false)
    }

    /**
     * 播完一段再继续下一段。
     *
     * Player 的 onDone 只有"正常播完"才回调，被打断时不会来，
     * 所以必须叠一个超时兜底，否则整个队列会永久挂住。
     */
    private suspend fun playAndWait(clip: Clip) {
        val estMs = (clip.samples.size.toLong() * 1000L / clip.sampleRate /
            clip.playbackSpeed.coerceAtLeast(0.5f)).toLong()
        withTimeoutOrNull(estMs + 5_000) {
            suspendCancellableCoroutine<Unit> { cont ->
                player.play(scope, clip.samples, clip.sampleRate, clip.playbackSpeed) {
                    if (cont.isActive) cont.resume(Unit)
                }
                cont.invokeOnCancellation { player.stop() }
            }
        }
    }

    fun shutdown() = release()
}
