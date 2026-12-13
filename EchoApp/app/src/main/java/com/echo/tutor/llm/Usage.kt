package com.echo.tutor.llm

/** 一次调用的用量。全部来自接口返回的 usage 字段，不是本地估的。 */
data class Usage(
    val prompt: Int = 0,
    val completion: Int = 0,
    /** 命中上下文缓存的输入 token（命中价是未命中的 1/50） */
    val cached: Int = 0,
    /** 真正计费的联网搜索次数 */
    val searchCount: Int = 0,
) {
    val total: Int get() = prompt + completion
    val miss: Int get() = (prompt - cached).coerceAtLeast(0)
    val cacheHitRate: Double get() = if (prompt <= 0) 0.0 else cached.toDouble() / prompt

    fun plus(o: Usage) = Usage(
        prompt = prompt + o.prompt,
        completion = completion + o.completion,
        cached = cached + o.cached,
        searchCount = searchCount + o.searchCount,
    )

    companion object {
        val ZERO = Usage()
    }
}

/**
 * 单价表（元 / 百万 tokens，空闲时段）。可被设置页覆盖。
 *
 * 金额永远只是**估算**：token 数是接口硬数据，但单价会调、有缓存折扣、
 * 各家服务商也不一样。所以界面主显示 token，金额标注"估算"。
 */
object Pricing {
    var cachedPerMillion: Double = 0.02
    var missPerMillion: Double = 1.0
    var outputPerMillion: Double = 4.0
    /** 每次成功联网搜索，$0.75/千次 ≈ 0.0054 元 */
    var perSearch: Double = 0.0054
    /** 云端 TTS：$0.225 / 万字符（半价期）≈ 0.00016 元/字符 */
    var perTtsChar: Double = 0.00016

    fun cost(u: Usage): Double =
        (u.miss * missPerMillion + u.cached * cachedPerMillion + u.completion * outputPerMillion) / 1_000_000.0 +
            u.searchCount * perSearch

    fun ttsCost(chars: Int): Double = chars * perTtsChar
}

/** 带用量的调用结果 */
data class LlmResult(val content: String, val usage: Usage)

data class AnalyzeResult(val analysis: Analysis, val usage: Usage)

data class OpeningResult(val en: String, val zh: String, val usage: Usage)

/** 带联网搜索的调用结果：正文 + 第一条引用（话题卡的「查看原文」就是它） */
data class WebChatResult(
    val content: String,
    val sourceUrl: String,
    val sourceTitle: String,
    val usage: Usage,
)

/** 桌宠「我来教你怎么说」的结果 */
data class TranslateResult(
    val en: String,
    val zh: String,
    /** 逐词对照，帮学生看清每个词对应哪 */
    val literal: String,
    /** 一个中国人容易说错的点 */
    val tip: String,
    val usage: Usage,
)
