package com.echo.tutor.data

import com.echo.tutor.llm.Topic

/**
 * 内置的三位老师 + 新手引导话题。
 *
 * 为什么只在预设里出现三位：本机实际的音色只有两个（内置女声 / 男声需下载），
 * 再多就是"名字不同、声音一样"的假选择。所以这三位按**音色 + 教法**分，
 * 不承诺口音——内置模型全是 en_US，说"英音"就是骗人。
 *
 * 新手引导老师固定是 Mike：第一次装 App 的人看到的就是他，他的第一句话
 * 不讲语法，讲"这个按钮怎么用"。
 */
object PresetTeachers {

    const val TUTORIAL_CATEGORY = "新手引导"
    const val TUTORIAL_TOPIC_ID = "tutorial:v1"

    private const val STYLE_MIKE = "标准陪练。只在会被误解时才改，不纠缠细枝末节；" +
        "每轮都用一句具体的追问把话头推回给学生，不替他回答。"

    private const val STYLE_RYAN = "话少、直接。只在会被听错的错误上停下来，不纠正口音之外的风格问题；" +
        "提问偏具体（什么时候、花了多少钱、后来怎么样），讨厌客套和空泛的感慨。"

    private const val STYLE_STELLA = "语速慢一点，愿意停下来纠用词和发音；" +
        "只要不地道就会指出来，但一次最多两处，改完会带学生读一遍。"

    /** 自定义老师的默认教法：不带强烈个性，免得用户自己起的名字配上一段莫名其妙的性格 */
    const val STYLE_CUSTOM = "标准陪练。只在会被误解时才改，不纠缠细枝末节；" +
        "每轮用一句具体的追问把话头推回给学生。"

    fun mike(now: Long = System.currentTimeMillis()): TeacherEntity = TeacherEntity(
        name = "Mike",
        accentZh = "美音 · 内置音色",
        voiceId = "local:lessac",
        avatarKey = "mike",
        styleZh = STYLE_MIKE,
        strictness = 1,
        speed = 0.9f,
        isTutorial = true,
        builtin = true,
        sortOrder = 0,
        createdAt = now,
    )

    fun ryan(now: Long = System.currentTimeMillis()): TeacherEntity = TeacherEntity(
        name = "Ryan",
        accentZh = "美音 · 男声",
        voiceId = "local:ryan",
        avatarKey = "ryan",
        styleZh = STYLE_RYAN,
        strictness = 0,
        speed = 0.88f,
        isTutorial = false,
        builtin = true,
        sortOrder = 1,
        createdAt = now,
    )

    fun stella(now: Long = System.currentTimeMillis()): TeacherEntity = TeacherEntity(
        name = "Stella",
        accentZh = "美音 · 内置女声",
        // v0.8.3 起没有云端音色了：Stella 用内置女声，靠更慢的语速和"愿意停下来纠"的教法区分
        voiceId = "local:lessac",
        avatarKey = "stella",
        styleZh = STYLE_STELLA,
        strictness = 1,
        speed = 0.82f,
        isTutorial = false,
        builtin = true,
        sortOrder = 2,
        createdAt = now,
    )

    fun presets(now: Long = System.currentTimeMillis()): List<TeacherEntity> =
        listOf(mike(now), ryan(now), stella(now))

    /**
     * 新手引导会话。
     *
     * 开场白是**写死的**，不走模型：
     * 1. 第一次进来的人那一刻可能还没填 Key，写死才能保证他一定看到引导；
     * 2. 这句话要精确指向"下面那个大按钮"，让模型重写反而会飘。
     */
    fun tutorialTopic(): Topic = Topic(
        id = TUTORIAL_TOPIC_ID,
        category = TUTORIAL_CATEGORY,
        openingEn = "Heads up before we chat — see the big button at the bottom? " +
            "Tap it once, then just talk to me. Nothing to hold. Try saying: Hi Mike.",
        openingZh = "聊之前先说个事——看到下面那个大按钮了吗？点一下，然后直接跟我说就行，不用按住。" +
            "先说句 Hi Mike 试试？",
        titleZh = "先花两分钟，教你怎么用",
    )
}
