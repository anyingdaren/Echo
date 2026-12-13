package com.echo.tutor.core

import android.content.Context
import com.echo.tutor.llm.Pricing

/**
 * 运行时设置。API Key 只存在本机 SharedPreferences，不上传任何地方。
 */
data class Settings(
    /** OpenAI 兼容的接口地址。DeepSeek / 豆包方舟 / 任意兼容网关都行 */
    val apiBase: String = "https://api.deepseek.com/v1",
    val apiKey: String = "",
    /** 2026-07-24 起 deepseek-chat / deepseek-reasoner 已下线，现行是 deepseek-flash */
    val model: String = "deepseek-flash",
    /** 示范语音的语速，0.85~0.9 最适合跟读 */
    val voiceSpeed: Float = 0.9f,
    /** 音色 id，见 VoiceManager.OPTIONS："local:lessac"（内置女声）/ "local:ryan"（需下载的男声） */
    val voiceId: String = "local:lessac",
    /** 严格度 0=只改会误解的 1=也能改不地道的 */
    val strictness: Int = 1,
    /** 发给模型的最近轮数（1 轮 = 一问一答）。3/4/6 可选，越短缓存命中率越高 */
    val recentTurns: Int = 4,
    /** 摘要触发阈值（token 估算）。超过就把更早的轮次压进摘要 */
    val summaryThreshold: Int = 1800,
    /** L3 学生画像开关 */
    val profileEnabled: Boolean = true,
    /** 联网出题开关。默认关：不是所有人都愿意每次换话题都花钱、等联网 */
    val webSearchEnabled: Boolean = false,
    /** 单价（元 / 百万 tokens），可改，改完只影响以后的账 */
    val priceCached: Double = 0.02,
    val priceMiss: Double = 1.0,
    val priceOutput: Double = 4.0,
    /** 每次联网搜索 */
    val priceSearch: Double = 0.0054,
) {
    val usable: Boolean get() = apiKey.isNotBlank() && apiBase.isNotBlank() && model.isNotBlank()

    /** 接口地址必须是 https。明文 http 会让 API Key 和对话内容在链路上被直接读走 */
    val baseSecure: Boolean get() = apiBase.trim().startsWith("https://", ignoreCase = true)

    /** 把单价推到全局，统计面板用 */
    fun applyPricing() {
        Pricing.cachedPerMillion = priceCached
        Pricing.missPerMillion = priceMiss
        Pricing.outputPerMillion = priceOutput
        Pricing.perSearch = priceSearch
    }
}

object Config {
    private const val PREF = "echo_prefs"

    /** 已下线的模型名，读到时自动换成现行名字 */
    private val RETIRED_MODELS = setOf(
        "deepseek-chat",
        "deepseek-reasoner",
        "deepseek-coder",
        "deepseek-v4-flash",
    )

    fun load(ctx: Context): Settings {
        val p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

        // 旧值迁移：填了已下线的模型名会直接 400
        val rawModel = p.getString("model", "deepseek-flash") ?: "deepseek-flash"
        val model = if (rawModel.trim().lowercase() in RETIRED_MODELS) "deepseek-flash" else rawModel

        // 音色从 Int 改成了 String（中间还短暂有过云端音色，v0.8.3 已删除），
        // 读到旧值一律折成本地：cloud:stella -> 女声，cloud:tide -> 男声
        val voiceId = com.echo.tutor.tts.VoiceManager.normalize(
            p.getString("voiceIdStr", null) ?: when (p.getInt("voiceId", 0)) {
                1 -> "local:ryan"
                else -> "local:lessac"
            }
        )

        val s = Settings(
            apiBase = p.getString("apiBase", "https://api.deepseek.com/v1") ?: "https://api.deepseek.com/v1",
            apiKey = p.getString("apiKey", "") ?: "",
            model = model,
            voiceSpeed = p.getFloat("voiceSpeed", 0.9f),
            voiceId = voiceId,
            strictness = p.getInt("strictness", 1),
            recentTurns = p.getInt("recentTurns", 4),
            summaryThreshold = p.getInt("summaryThreshold", 1800),
            profileEnabled = p.getBoolean("profileEnabled", true),
            webSearchEnabled = p.getBoolean("webSearchEnabled", false),
            priceCached = p.getFloat("priceCached", 0.02f).toDouble(),
            priceMiss = p.getFloat("priceMiss", 1.0f).toDouble(),
            priceOutput = p.getFloat("priceOutput", 4.0f).toDouble(),
            priceSearch = p.getFloat("priceSearch", 0.0054f).toDouble(),
        )
        s.applyPricing()
        return s
    }

    fun save(ctx: Context, s: Settings) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString("apiBase", s.apiBase)
            .putString("apiKey", s.apiKey)
            .putString("model", s.model)
            .putFloat("voiceSpeed", s.voiceSpeed)
            .putString("voiceIdStr", s.voiceId)
            .putInt("strictness", s.strictness)
            .putInt("recentTurns", s.recentTurns)
            .putInt("summaryThreshold", s.summaryThreshold)
            .putBoolean("profileEnabled", s.profileEnabled)
            .putBoolean("webSearchEnabled", s.webSearchEnabled)
            .putFloat("priceCached", s.priceCached.toFloat())
            .putFloat("priceMiss", s.priceMiss.toFloat())
            .putFloat("priceOutput", s.priceOutput.toFloat())
            .putFloat("priceSearch", s.priceSearch.toFloat())
            .apply()
        s.applyPricing()
    }
}
