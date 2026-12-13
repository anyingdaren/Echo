package com.echo.tutor.llm

/** 判定档位 */
enum class Verdict {
    OK,        // 这句没问题
    MINOR,     // 能懂但不地道
    MUST_FIX,  // 会被误解或明显错误
    UNCLEAR;   // 怀疑识别错了

    companion object {
        fun parse(s: String?): Verdict = when (s?.trim()?.lowercase()) {
            "ok" -> OK
            "minor" -> MINOR
            "must_fix", "mustfix", "fix" -> MUST_FIX
            "unclear" -> UNCLEAR
            else -> OK
        }
    }
}

data class Diff(val from: String, val to: String)

/** 一次分析的完整结果 */
data class Analysis(
    val verdict: Verdict,
    val heard: String,
    val corrected: String,
    /** 改后那句英文的中文翻译——用户需要靠它确认自己理解了"为什么这么改" */
    val correctedZh: String,
    val diffs: List<Diff>,
    val reasonZh: String,
    val replyEn: String,
    val replyZh: String,
) {
    val needRepeat: Boolean get() = verdict == Verdict.MINOR || verdict == Verdict.MUST_FIX
    val needConfirm: Boolean get() = verdict == Verdict.UNCLEAR
}

/** 会话里的一条消息，直接给 Compose 渲染 */
data class Msg(
    val id: Long,
    val type: Type,
    val en: String = "",
    val zh: String = "",
    val text: String = "",
    val original: String = "",
    val corrected: String = "",
    val correctedZh: String = "",
    val diffs: List<Diff> = emptyList(),
    val reason: String = "",
    val badgeOk: Boolean = true,
    val heardUncertain: Boolean = false,
) {
    enum class Type { TUTOR, USER, HEARD, CORRECTION, BADGE }
}

/** 话题。v1 用预置安全话题，不接实时新闻——LLM 编新闻的代价太大 */
data class Topic(
    val id: String,
    val category: String,
    val openingEn: String,
    val openingZh: String,
    /** 侧边栏用的短标题，不填就退回 category */
    val titleZh: String = "",
    /** 场景类话题：学生这一轮要完成什么（注入给模型，防止老师替学生把话说完了） */
    val sceneTaskZh: String = "",
    /** 联网话题的来源，卡片上要显示，也是"不编造"的最后一道防线 */
    val sourceName: String = "",
    val sourceUrl: String = "",
    val publishedAt: Long = 0,
    /**
     * 话题背景，只有热点和自定义会填：
     * - 热点：选定那条新闻的正文要点（联网抓的）
     * - 自定义：模型对"用户想聊什么"的理解
     *
     * 它会跟着会话落库，每轮注入 system。不填就是内置话题。
     */
    val contextZh: String = "",
)

object Topics {
    val all: List<Topic> = listOf(
        Topic(
            "ai_bubble", "科技",
            "Everyone keeps talking about AI these days. Do you think it's changing how you work, or is it still mostly hype?",
            "现在人人都在聊 AI。你觉得它真的在改变你的工作，还是大部分是炒作？",
            "AI 到底改变了什么"
        ),
        Topic(
            "commute", "生活",
            "How long is your commute? I'm curious whether people in your city have gotten used to long rides.",
            "你通勤要多久？我挺好奇你所在城市的人是不是已经习惯长距离通勤了。",
            "你的通勤有多长"
        ),
        Topic(
            "job_change", "职场",
            "A lot of people switched jobs in the past two years. Have you ever thought about leaving yours?",
            "这两年很多人跳槽。你有没有想过离开现在的工作？",
            "有没有想过跳槽"
        ),
        Topic(
            "food_delivery", "生活",
            "Delivery apps have basically replaced cooking for a lot of people. Do you still cook?",
            "外卖 App 基本上替很多人解决了做饭。你现在还自己下厨吗？",
            "你还自己做饭吗"
        ),
        Topic(
            "travel_plan", "旅行",
            "If you could take a week off next month, where would you go and why?",
            "如果下个月能休一周，你会去哪，为什么？",
            "休假一周去哪"
        ),
        Topic(
            "movie", "文化",
            "What's the last movie or show that actually surprised you? Most things feel predictable to me lately.",
            "你最近看的哪部电影或剧真的让你意外？我最近觉得大部分都挺套路。",
            "最近哪部片让你意外"
        ),
        Topic(
            "health", "生活",
            "Do you get enough sleep? I keep reading that people are sleeping less than ten years ago.",
            "你睡够了吗？我一直看到说现在人比十年前睡得少。",
            "你睡够了吗"
        ),
        Topic(
            "english", "学习",
            "Why do you want to improve your English? Was there a specific moment that made you decide?",
            "你为什么要提升英语？有没有某个具体时刻让你下决心？",
            "为什么想练英语"
        ),
        Topic(
            "money", "职场",
            "Do you think salary is the most important thing in a job, or would you trade money for time?",
            "你觉得薪资是工作里最重要的吗，还是你愿意用钱换时间？",
            "钱和时间的取舍"
        ),
        Topic(
            "city", "生活",
            "What's one thing about your city that visitors always get wrong?",
            "关于你所在的城市，有一件事外地人总是搞错，是什么？",
            "外地人总搞错的本地事"
        ),
        Topic(
            "phone", "科技",
            "How many hours a day do you spend on your phone? Be honest.",
            "你每天花多少小时在手机上？老实说。",
            "每天刷几小时手机"
        ),
        Topic(
            "childhood", "文化",
            "What did you want to be when you were a kid? Did it change a lot?",
            "你小时候想做什么？后来变化大吗？",
            "小时候想做什么"
        ),
    )

    fun random(exclude: String? = null): Topic =
        all.filter { it.id != exclude }.random()
}
