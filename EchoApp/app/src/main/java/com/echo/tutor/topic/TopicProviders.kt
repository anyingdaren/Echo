package com.echo.tutor.topic

import com.echo.tutor.core.Settings
import com.echo.tutor.llm.LlmClient
import com.echo.tutor.llm.Topic
import org.json.JSONObject

/**
 * 话题来源。四类实现，UI 上按分类 chips 呈现：
 *   内置（120 条，离线兜底）/ 场景（12 个，角色+任务）/ 联网（真实热点，带来源）/ 自定义
 */
interface TopicProvider {
    val id: String
    val displayName: String
    val requiresNetwork: Boolean
    suspend fun fetch(category: String, count: Int, exclude: String?): List<Topic>
}

/** 兼容旧调用点。真正的数据在 TopicBank 里（8 类 120 条） */
object BuiltinTopics {
    val categories: List<String> get() = TopicBank.categories
    val all: List<Topic> get() = TopicBank.all

    fun byCategory(cat: String): List<Topic> = TopicBank.byCategory(cat)

    fun random(cat: String, exclude: String?): Topic? = TopicBank.random(cat, exclude)
}

// ---------------- 场景：角色 + 任务都写死，只让模型生成开场白 ----------------

data class SceneSpec(
    val id: String,
    val titleZh: String,
    val userRole: String,
    val aiRole: String,
    val taskZh: String,
    val openingEn: String,
    val openingZh: String,
)

object Scenes {
    val all: List<SceneSpec> = listOf(
        SceneSpec(
            "hotel", "酒店投诉", "客人", "前台",
            "房间空调坏了，要求换房，并争取一点补偿（早餐券或延迟退房）",
            "Front desk, good evening. How can I help you?",
            "前台，晚上好。有什么可以帮您？"
        ),
        SceneSpec(
            "restaurant", "餐厅点餐", "顾客", "服务员",
            "你对坚果过敏，需要问清配料再点单",
            "Good evening, are you ready to order?",
            "晚上好，可以点餐了吗？"
        ),
        SceneSpec(
            "interview", "求职面试", "候选人", "面试官",
            "讲一段工作上的失败经历，并说明你从中学到了什么",
            "Thanks for coming in. Tell me about a time something went wrong at work.",
            "谢谢你来。说一次工作上出问题的时候。"
        ),
        SceneSpec(
            "airport", "机场值机", "旅客", "地勤",
            "行李超重了，想办法少花钱：取出物品、改成随身、或者付费",
            "Could I see your passport and booking reference, please?",
            "可以看一下您的护照和订单号吗？"
        ),
        SceneSpec(
            "doctor", "医院看病", "病人", "医生",
            "描述症状、持续了多久、有没有试过什么办法",
            "What brings you in today?",
            "今天哪里不舒服？"
        ),
        SceneSpec(
            "renting", "租房看房", "租客", "中介",
            "问清押金、谁负责维修、提前退租怎么算",
            "So this is the unit — what do you think?",
            "这就是房子，你觉得怎么样？"
        ),
        SceneSpec(
            "ielts", "雅思 Part 2", "考生", "考官",
            "描述一个你去过的、觉得有意思的地方，说满一分钟",
            "I'd like you to describe a place you've visited that you found interesting.",
            "请描述一个你去过的、觉得有意思的地方。"
        ),
        SceneSpec(
            "support", "电话客服", "客户", "客服",
            "网费被重复扣款，要求查清并退款",
            "Thanks for calling. Could you tell me what the issue is?",
            "感谢来电。可以说一下是什么问题吗？"
        ),
        SceneSpec(
            "cafe", "咖啡馆点单", "顾客", "店员",
            "你不确定喝什么，让店员推荐，并问清有没有无糖选项",
            "Hi there, what can I get started for you?",
            "你好，想喝点什么？"
        ),
        SceneSpec(
            "lost", "问路求助", "游客", "路人",
            "你手机没电了，要去某个博物馆，问清怎么走、大概多久",
            "You look a bit lost — need a hand?",
            "你看起来有点迷路，需要帮忙吗？"
        ),
        SceneSpec(
            "party", "社交场合", "客人", "主人",
            "你谁都不认识，找到一个人聊起来，并问到对方的职业",
            "Hey, I don't think we've met. I'm Daniel — how do you know the host?",
            "嗨，我们好像没见过。我是 Daniel，你怎么认识主人的？"
        ),
        SceneSpec(
            "bank", "银行开卡", "客户", "柜员",
            "你要开一个储蓄账户，问清需要什么材料、有没有年费",
            "Good morning, how can I help you today?",
            "早上好，有什么可以帮您？"
        ),
    )

    fun toTopic(s: SceneSpec): Topic = Topic(
        id = "scene:${s.id}",
        category = "场景",
        openingEn = s.openingEn,
        openingZh = s.openingZh,
        titleZh = s.titleZh,
        sceneTaskZh = "学生演${s.userRole}，你演${s.aiRole}。学生的任务：${s.taskZh}。不要替学生完成，用提问把话头交给他。",
    )
}

// ---------------- 四个 Provider ----------------

class BuiltinProvider : TopicProvider {
    override val id = "builtin"
    override val displayName = "内置话题"
    override val requiresNetwork = false

    override suspend fun fetch(category: String, count: Int, exclude: String?): List<Topic> =
        TopicBank.pick(category, count, exclude)
}

class SceneProvider : TopicProvider {
    override val id = "scene"
    override val displayName = "场景对话"
    override val requiresNetwork = false

    override suspend fun fetch(category: String, count: Int, exclude: String?): List<Topic> =
        Scenes.all.map { Scenes.toTopic(it) }.filter { it.id != exclude }
}

/**
 * 联网热点：**两段式**。
 *
 * 第一段 [fetchNews]：用户给方向（"最近的 AI 芯片"），联网搜出 3 条真实新闻，
 * 只给标题 + 摘要 + 来源，**不写开场白**——用户这一刻是在挑新闻，不是在挑开场白。
 *
 * 第二段 [digest]：用户选定一条之后，再联网把这条新闻的正文看清楚，
 * 产出「中文背景要点 + 开场白」。背景要点会存进会话，之后每轮注入 system。
 *
 * 拆两段的原因：一次调用既找三条又写三句开场白，开场白必然是脱离正文瞎猜的，
 * 进对话两轮就退化成泛泛的开放问题——这正是这个版本要修的东西。
 *
 * 3 条是同一个搜索过程里出来的，不是 3 次计费。失败返回空列表，
 * 由 UI 降级到内置话题——不能因为网不好就让用户卡在空白页。
 */
class WebProvider(private val llm: LlmClient) : TopicProvider {
    override val id = "web"
    override val displayName = "热点话题"
    override val requiresNetwork = true

    override suspend fun fetch(category: String, count: Int, exclude: String?): List<Topic> = emptyList()

    /** 第一段：3 条候选新闻 */
    suspend fun fetchNews(settings: Settings, query: String): List<Topic> {
        val user = buildString {
            append("我想聊这个方向：").append(query.ifBlank { "科技与生活" }).append('\n')
            append("找最近 3~7 天内的新闻，给 3 条不同角度的。")
        }
        val r = runCatching {
            llm.chatWithWeb(settings, com.echo.tutor.llm.Prompts.TOPIC_WEB, user)
        }.getOrNull() ?: return emptyList()

        val url = r.sourceUrl
        return parseTopics(r.content).mapNotNull { o ->
            val title = o.optString("title_zh", "").trim()
            // 摘要都没有的条目直接丢：卡片上只剩标题，用户没法判断要不要选它
            val summary = o.optString("summary_zh", "").trim()
            if (title.isBlank()) {
                null
            } else {
                Topic(
                    id = "web:${title.hashCode()}",
                    category = "热点",
                    // 开场白留空：选定之后由 digest 生成
                    openingEn = "",
                    openingZh = "",
                    titleZh = title,
                    sourceName = o.optString("source_name", ""),
                    sourceUrl = url,
                    publishedAt = parseDate(o.optString("published_at", "")),
                    contextZh = summary,
                )
            }
        }.take(3)
    }

    /**
     * 第二段：把选定那条新闻的正文搜清楚，写背景要点 + 开场白。
     * 失败返回 null，UI 让用户重试——**不要**用候选卡片上的短摘要凑合当背景，
     * 那点信息撑不起 6 轮对话。
     */
    suspend fun digest(settings: Settings, picked: Topic): Topic? {
        val user = buildString {
            append("新闻标题：").append(picked.titleZh).append('\n')
            if (picked.sourceName.isNotBlank()) append("来源：").append(picked.sourceName).append('\n')
            if (picked.publishedAt > 0) {
                append("日期：")
                append(
                    java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA)
                        .format(java.util.Date(picked.publishedAt))
                )
                append('\n')
            }
            if (picked.contextZh.isNotBlank()) {
                append("我看到的摘要：").append(picked.contextZh).append('\n')
            }
            append("请搜这条新闻的正文，按格式输出。")
        }
        val r = runCatching {
            llm.chatWithWeb(settings, com.echo.tutor.llm.Prompts.TOPIC_WEB_DIGEST, user)
        }.getOrNull() ?: return null

        val o = objOf(r.content) ?: return null
        val en = o.optString("opening_en", "").trim()
        val ctx = o.optString("context_zh", "").trim()
        if (en.isBlank() || ctx.isBlank()) return null

        return picked.copy(
            openingEn = en,
            openingZh = o.optString("opening_zh", "").trim(),
            contextZh = ctx,
        )
    }

    /** 模型偶尔只给一个对象、或者套了代码块，这里做宽松解析 */
    private fun parseTopics(raw: String): List<JSONObject> {
        val obj = objOf(raw) ?: return emptyList()
        val arr = obj.optJSONArray("topics")
        if (arr == null) {
            return if (obj.optString("title_zh", "").isNotBlank()) listOf(obj) else emptyList()
        }
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }

    private fun parseDate(s: String): Long {
        if (s.isBlank()) return 0L
        return runCatching {
            java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA)
                .parse(s.trim())?.time ?: 0L
        }.getOrDefault(0L)
    }
}

/** 用户自己出题：**先判断他想聊什么**，再写开场白。不联网。 */
class CustomProvider(private val llm: LlmClient) : TopicProvider {
    override val id = "custom"
    override val displayName = "我自己出题"
    override val requiresNetwork = true

    suspend fun build(userInput: String, settings: Settings): Topic? {
        val r = llm.chat(
            s = settings,
            system = com.echo.tutor.llm.Prompts.TOPIC_CUSTOM,
            user = "我想练：$userInput",
            temperature = 0.8,
        )
        val o = objOf(r.content) ?: return null
        val en = o.optString("opening_en", "").trim()
        val intent = o.optString("intent_zh", "").trim()
        val angle = o.optString("angle_zh", "").trim()
        if (en.isBlank()) return null
        // 模型判定方向不合适时不会直说，会把 intent 写成这句；当作失败，让用户换个话题
        if (intent.contains("不适合")) return null

        return Topic(
            id = "custom:${userInput.take(24).hashCode()}",
            category = "自定义",
            openingEn = en,
            openingZh = o.optString("opening_zh", "").trim(),
            // 首页标签用"他到底想聊什么"，比把他输入的原句截一半准得多
            titleZh = intent.ifBlank { userInput.take(14) },
            contextZh = buildString {
                if (intent.isNotBlank()) append("学生想聊：").append(intent)
                if (angle.isNotBlank()) {
                    if (isNotEmpty()) append('\n')
                    append("可以展开的角度：").append(angle)
                }
            },
        )
    }

    override suspend fun fetch(category: String, count: Int, exclude: String?): List<Topic> = emptyList()
}

/** 从模型回复里抠出一个 JSON 对象。容忍前后的废话和 ``` 代码块 */
internal fun objOf(raw: String): JSONObject? {
    val t = raw.trim()
    val s = t.indexOf('{')
    val e = t.lastIndexOf('}')
    if (s < 0 || e <= s) return null
    return runCatching { JSONObject(t.substring(s, e + 1)) }.getOrNull()
}
