package com.echo.tutor.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 一位老师。
 *
 * v0.7 之前"老师"是硬编码在界面上的一个名字（Mike · 美音），全 App 只有一张头像、
 * 一个全局音色。现在老师是一个实体：他带自己的音色、语速、严格度、说话风格，
 * 以及**自己那份**学生画像（见 [TeacherProfileEntity]）——你换一个老师，
 * 他记得的东西是另一套。
 */
@Entity(tableName = "teachers")
data class TeacherEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** 显示名，如 "Mike" */
    val name: String = "",
    /** 口音/音色的说明，如 "美音 · 内置" */
    val accentZh: String = "",
    /** 绑定音色，见 VoiceManager.OPTIONS */
    val voiceId: String = "local:lessac",
    /** 内置头像的 asset 名（avatars/<key>.png）；用户换过就用 filesDir 里的图 */
    val avatarKey: String = "mike",
    /** 注入 system 的"这位老师怎么教书" */
    val styleZh: String = "",
    /** 0=只改会误解的 1=也能改不地道的 */
    val strictness: Int = 1,
    /** 示范语速，跟读场景 0.85~0.9 最合适 */
    val speed: Float = 0.9f,
    /** 新手引导老师：他的会话会带上"每轮教一个功能"的脚本 */
    val isTutorial: Boolean = false,
    /** 内置老师不能删，只能改头像 */
    val builtin: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Long = 0,
)

/**
 * 一位老师对这个学生的印象。
 *
 * 为什么按老师分而不是全 App 一张：Mike 那边你老漏三单 -s，Lily 那边不该拿这个说你，
 * 她没教过你这条。记忆隔离不是洁癖，是让"换老师"这件事真的成立。
 *
 * 压缩策略：errorsJson 只留最有信息量的 12 组（按 count，30 天没复现的衰减到 0 后
 * 归进 masteredJson），标签归并走一次小模型调用。
 */
@Entity(tableName = "teacher_profile")
data class TeacherProfileEntity(
    @PrimaryKey val teacherId: Long,
    /** [{key,label,count,missCount,lastSeen,samples[]}] */
    val errorsJson: String = "[]",
    val masteredJson: String = "[]",
    /** 跟这位老师聊过的话题标题，最多留 12 条，超了挤掉最旧的 */
    val topicsJson: String = "[]",
    val estLevel: String = "B1",
    val totalRounds: Int = 0,
    val totalSessions: Int = 0,
    val updatedAt: Long = 0,
)

/**
 * 一个会话 = 一位老师 + 一个话题 + 它的全部消息 + 它的摘要与花费。
 *
 * 注意 [summaryJson] / [summaryUpToSeq] 这一对：摘要是**增量**压缩出来的，
 * summaryUpToSeq 记住"已经压到第几条 seq"，下次只压这之后的部分，
 * 否则每次都要重压全部历史，成本会变成平方级。
 */
@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** 归属老师。0 = 迁移前的老数据，迁移时会指派给默认老师 */
    val teacherId: Long = 0,
    /** 话题 id 与来源（v0.4/v0.5 接多来源时用） */
    val topicId: String = "",
    val providerId: String = "builtin",
    val category: String = "",
    /** 首页显示什么 */
    val titleEn: String = "",
    val titleZh: String = "",
    /** 联网话题的来源与时间（v0.5 用） */
    val sourceName: String = "",
    val sourceUrl: String = "",
    val publishedAt: Long = 0,
    /** 重建 Topic 需要它，否则续聊时话题丢了 */
    val openingEn: String = "",
    val openingZh: String = "",
    /**
     * 这条会话的话题背景。只有两种来源会填：
     * - 热点：选定那条新闻的正文要点（联网抓来的）。老师后续每一轮都要贴着它说，
     *   否则"新闻话题"聊两轮就退化成一个泛泛的开放问题。
     * - 自定义：模型对"用户到底想聊什么"的理解，防止聊着聊着跑偏到别的主题。
     * 内置话题和场景话题留空。
     */
    val topicContextZh: String = "",
    /**
     * 场景类的"导演指令"。不存的话，续聊时角色扮演的设定就丢了，
     * 模型很可能开始替学生把话说掉。
     */
    val sceneTaskZh: String = "",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    /** 首页第二行那段文字 */
    val lastPreview: String = "",
    /**
     * 上一句是谁说的、卡在哪个状态。首页据此决定加「你：」前缀还是「待跟读」标签：
     * tutor / mine / pending / passed / skipped
     */
    val lastPreviewState: String = "",
    val messageCount: Int = 0,
    val roundCount: Int = 0,
    /** L1 摘要（见 memory/Summary.kt 的 schema） */
    val summaryJson: String = "",
    val summaryUpToSeq: Long = 0,
    /** 累计消耗，冗余存储为了让首页直接显示而不用聚合查询 */
    val promptTokens: Long = 0,
    val completionTokens: Long = 0,
    val costCny: Double = 0.0,
    val archived: Boolean = false,
)

/**
 * 完整可重建信息，不只是显示文本。
 * 续聊时靠 original/corrected/correctedZh/diffsJson/reason 重建 Analysis 对象。
 */
@Entity(tableName = "messages", indices = [Index("sessionId")])
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    /** 会话内自增序号，= 内存里的 Msg.id */
    val seq: Long,
    /** TUTOR / USER / HEARD / CORRECTION / BADGE */
    val type: String,
    val en: String = "",
    val zh: String = "",
    val text: String = "",
    val original: String = "",
    val corrected: String = "",
    val correctedZh: String = "",
    val diffsJson: String = "",
    val reason: String = "",
    val badgeOk: Boolean = true,
    val heardUncertain: Boolean = false,
    /** 这条消息对应的朗读文本，供"重播"用 */
    val tutorEn: String = "",
    val createdAt: Long = 0,
)

/**
 * 每次调用一条。成本要落库而不是查询时现算：
 * 单价会变，历史账要冻结，以后改价不影响已经记下的账。
 */
@Entity(tableName = "usage_log", indices = [Index("sessionId")])
data class UsageLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val ts: Long,
    /** opening / analyze / summarize / topic / tts */
    val kind: String,
    val model: String = "",
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val cachedTokens: Int = 0,
    val searchCount: Int = 0,
    val ttsChars: Int = 0,
    val costCny: Double = 0.0,
)

/**
 * L3 学生画像：跨会话，单行（id 恒为 1）。
 *
 * 这是 Echo 真正的"长期记忆"——老师记的不是聊过什么，是"这个学生常犯什么错"。
 * 每轮从 analyze 返回的 diffs 机械计数就能更新，不需要额外 LLM 调用。
 * 字段先用 JSON 存，避免过早设计成关系表。
 */
@Entity(tableName = "learner_profile")
data class LearnerProfileEntity(
    @PrimaryKey val id: Int = 1,
    /** [{pattern, count, missCount, lastSeen, samples[]}] */
    val errorsJson: String = "[]",
    val masteredJson: String = "[]",
    val vocabKnownJson: String = "[]",
    val vocabStrugglingJson: String = "[]",
    val estLevel: String = "B1",
    val totalRounds: Int = 0,
    val totalSessions: Int = 0,
    val updatedAt: Long = 0,
)
