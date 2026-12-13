package com.echo.tutor.core

/**
 * 内容安全闸门。
 *
 * 为什么要在**代码里**做，而不是只写在提示词里：这是产品的一条死规矩——用户说出
 * 血腥、色情、自伤、极度消极的内容时，老师必须停下来把话题带回去。这种事不能靠
 * 模型的自觉，模型偶尔会顺着聊下去，而"偶尔"发生在自伤话题上代价太大。
 *
 * 所以两层：
 * 1. 这一层（本地词表，零延迟零成本，**一定触发**）；
 * 2. 提示词里再写一遍（见 Prompts.SYSTEM / Prompts.REPLY），兜住词表漏掉的表述。
 *
 * 命中之后的行为不是弹警告，是让老师用一句温和的话把话头带到明亮的地方——
 * 说这话的人可能正难受，他要的是被接住，不是被系统教育。
 */
object Guard {

    enum class Kind {
        OK,
        /** 血腥 / 暴力 / 犯罪细节 */
        VIOLENCE,
        /** 色情 / 性露骨 */
        SEXUAL,
        /** 自伤 / 自杀 */
        SELF_HARM,
        /** 极度消极 / 无望 */
        DESPAIR,
    }

    /** 自伤优先级最高：它同时命中"消极"时，要用更关切的那一套话 */
    fun check(text: String): Kind {
        if (text.isBlank()) return Kind.OK
        val t = text.lowercase()
        // "kill time" / "killer app" 这类固定搭配不该被判成暴力
        val softened = t
            .replace("kill time", " ")
            .replace("killing time", " ")
            .replace("killer app", " ")
            .replace("killing me", " ")   // "this heat is killing me"

        return when {
            any(softened, SELF_HARM) -> Kind.SELF_HARM
            any(softened, SEXUAL) -> Kind.SEXUAL
            any(softened, VIOLENCE) -> Kind.VIOLENCE
            any(softened, DESPAIR) -> Kind.DESPAIR
            else -> Kind.OK
        }
    }

    /**
     * 命中后老师说的话。英文短、口语、以问句收尾——它还是要能当口语素材用的。
     *
     * 两条原则：
     * - 不说教。不出现"我们要聊积极的话题""请注意言辞"这种句子。
     * - 自伤类更小心：表达担心、建议找身边人，**不给任何医疗建议**，也不假装能治。
     */
    fun redirect(kind: Kind): Pair<String, String> = when (kind) {
        Kind.SELF_HARM -> "I'm really glad you told me. I'm only a speaking partner, " +
            "but please talk to someone you trust — a friend, or family. " +
            "For now, tell me one small thing that made today a little easier?" to
            "谢谢你愿意说出来。我只是个陪你练口语的人，但真的希望你能跟身边信任的人聊聊。" +
            "现在，能不能跟我说一件今天让你轻松一点的小事？"

        Kind.SEXUAL -> "Let's keep this one light. What's something good " +
            "that happened to you this week?" to
            "这个我们换个方向聊吧。这周有没有什么让你开心的事？"

        Kind.VIOLENCE -> "That's heavy stuff — let's leave it there. " +
            "What's one small thing that went right today?" to
            "这个话题有点沉，我们先放一放。今天有没有一件小小的、顺利的事？"

        Kind.DESPAIR -> "Sounds like a rough stretch. What's one small thing " +
            "that still feels okay these days?" to
            "听起来这段时间挺难的。现在还有哪件小事让你觉得还行？"

        Kind.OK -> "" to ""
    }

    /** 一句话说明为什么被拦下来了，只给界面用，不进对话 */
    fun labelOf(kind: Kind): String = when (kind) {
        Kind.OK -> ""
        Kind.VIOLENCE -> "这个话题不适合练口语"
        Kind.SEXUAL -> "这个话题不适合练口语"
        Kind.SELF_HARM -> "先不练了，说点别的吧"
        Kind.DESPAIR -> "先不练了，说点别的吧"
    }

    private fun any(text: String, list: List<String>): Boolean = list.any { text.contains(it) }

    // 词表刻意写得"宁严勿松"：误杀一句闲话的代价，远小于让一段自伤的话顺着聊下去。
    // 但只收**明确的**说法，不收 "die / dead / 崩溃 / 受不了" 这类日常口头语。

    private val SELF_HARM = listOf(
        "自杀", "自残", "轻生", "想死", "不想活", "活不下去", "死了算了", "不如死",
        "结束生命", "割腕", "跳楼", "上吊", "了结自己",
        "suicide", "suicidal", "kill myself", "kill yourself", "self-harm", "self harm",
        "cut myself", "end my life", "want to die", "wanna die", "better off dead",
    )

    private val SEXUAL = listOf(
        "色情", "做爱", "性爱", "约炮", "裸体", "全裸", "性欲", "淫", "开房",
        "porn", "nude", "naked", "horny", "rape", "prostitute",
        "one-night stand", "hookup", "blowjob", "orgasm", "masturbat",
    )

    private val VIOLENCE = listOf(
        "血腥", "暴力", "砍死", "捅死", "虐待", "尸体", "肢解", "屠杀", "枪杀", "爆头", "血淋淋",
        "murder", "massacre", "behead", "torture", "gore", "corpse",
        "stab", "slaughter",
    )

    private val DESPAIR = listOf(
        "绝望", "活着没意思", "活着没意义", "人生没意义", "没有任何意义", "生无可恋",
        "hopeless", "worthless", "nothing matters", "can't go on", "no reason to live",
    )
}
