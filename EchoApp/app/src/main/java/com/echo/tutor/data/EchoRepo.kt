package com.echo.tutor.data

import android.content.Context
import com.echo.tutor.llm.Diff
import com.echo.tutor.llm.Msg
import com.echo.tutor.llm.Topic
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 会话持久化的唯一入口。UI 和 SessionEngine 都不直接碰 DAO。
 */
class EchoRepo(ctx: Context) {

    private val db = EchoDb.get(ctx)
    private val teachers = db.teachers()
    private val teacherProfiles = db.teacherProfiles()
    private val sessions = db.sessions()
    private val messages = db.messages()
    private val usages = db.usages()

    val sessionList: Flow<List<SessionEntity>> = sessions.observeAll()
    val teacherList: Flow<List<TeacherEntity>> = teachers.observeAll()

    // ---------------- 老师 ----------------

    suspend fun allTeachers(): List<TeacherEntity> = teachers.all()

    suspend fun teacher(id: Long): TeacherEntity? = teachers.byId(id)

    suspend fun teacherCount(): Int = teachers.count()

    /**
     * 第一次运行（或用户清空全部数据后）播三位预设老师。
     *
     * 返回 Mike 的 id——迁移过来的老会话要指派给他，否则那些记录会挂在 teacherId=0 下，
     * 首页查不到老师，变成永远打不开的孤儿。
     */
    suspend fun seedPresets(): Long {
        val now = System.currentTimeMillis()
        var mikeId = 0L
        PresetTeachers.presets(now).forEach { t ->
            val id = teachers.insert(t)
            if (t.isTutorial) mikeId = id
        }
        return mikeId
    }

    suspend fun assignOrphanSessions(teacherId: Long) = sessions.assignOrphans(teacherId)

    suspend fun updateTeacher(t: TeacherEntity) = teachers.update(t)

    suspend fun insertTeacher(t: TeacherEntity): Long = teachers.insert(t)

    /** 删老师：连带删掉他的会话、画像。内置老师不允许删（由调用方保证） */
    suspend fun deleteTeacher(id: Long) {
        for (s in sessions.byTeacher(id)) {
            messages.deleteForSession(s.id)
            usages.deleteForSession(s.id)
            sessions.delete(s.id)
        }
        teacherProfiles.clear(id)
        teachers.delete(id)
    }

    /**
     * v0.7 之前画像只有一份（learner_profile 单行）。迁移时把它挪给 Mike，
     * 老用户的学习记录不至于凭空清零。
     */
    suspend fun migrateLegacyProfile(teacherId: Long) {
        val old = db.profiles().get() ?: return
        if (teacherProfiles.get(teacherId) != null) return
        if (old.errorsJson == "[]" && old.masteredJson == "[]") return
        teacherProfiles.upsert(
            TeacherProfileEntity(
                teacherId = teacherId,
                errorsJson = old.errorsJson,
                masteredJson = old.masteredJson,
                estLevel = old.estLevel,
                totalRounds = old.totalRounds,
                totalSessions = old.totalSessions,
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    // ---------------- 会话 ----------------

    suspend fun createSession(
        teacherId: Long,
        topic: Topic,
        now: Long = System.currentTimeMillis(),
    ): Long = sessions.insert(
        SessionEntity(
            teacherId = teacherId,
            topicId = topic.id,
            providerId = providerOf(topic.id),
            category = topic.category,
            titleEn = topic.openingEn,
            titleZh = topic.titleZh.ifBlank { topic.category },
            sourceName = topic.sourceName,
            sourceUrl = topic.sourceUrl,
            publishedAt = topic.publishedAt,
            openingEn = topic.openingEn,
            openingZh = topic.openingZh,
            topicContextZh = topic.contextZh,
            createdAt = now,
            updatedAt = now,
            sceneTaskZh = topic.sceneTaskZh,
            lastPreview = topic.openingEn,
            lastPreviewState = PREVIEW_TUTOR,
        )
    )

    suspend fun session(id: Long): SessionEntity? = sessions.byId(id)

    suspend fun sessionCount(): Int = sessions.count()

    /** 从已存会话重建 Topic，续聊时没有它就等于话题丢了 */
    suspend fun topicOf(s: SessionEntity): Topic = Topic(
        id = s.topicId,
        category = s.category,
        openingEn = s.openingEn,
        openingZh = s.openingZh,
        titleZh = s.titleZh,
        sceneTaskZh = s.sceneTaskZh,
        sourceName = s.sourceName,
        sourceUrl = s.sourceUrl,
        publishedAt = s.publishedAt,
        contextZh = s.topicContextZh,
    )

    // ---------------- 学习档案 ----------------

    /** 每天说了几句英文，跨老师合计 */
    suspend fun dayCounts(): List<DayCount> = messages.dayCounts()

    /** 批改记录，新的在前 */
    suspend fun practiceLog(limit: Int = 400): List<PracticeRow> = messages.practiceLog(limit)

    /** 每位老师陪我说了多少句 */
    suspend fun roundsByTeacher(): List<TeacherRounds> = messages.roundsByTeacher()

    /** 所有老师的画像行，档案页要把它们合成一份"综合印象" */
    suspend fun allTeacherProfiles(): List<TeacherProfileEntity> =
        teachers.all().map { teacherProfiles.get(it.id) ?: TeacherProfileEntity(teacherId = it.id) }

    suspend fun deleteSession(id: Long) {
        messages.deleteForSession(id)
        usages.deleteForSession(id)
        sessions.delete(id)
    }

    /** 清空一切：老师、会话、画像、账本。清完由调用方重新播种 */
    suspend fun clearAll() {
        messages.clear()
        usages.clear()
        teacherProfiles.clearAll()
        db.profiles().clear()
        sessions.clear()
        teachers.clear()
    }

    // ---------------- 消息 ----------------

    /**
     * 落一条消息，顺手更新首页那一行。
     *
     * 预览的文字和状态是**一起**写进去的：首页要区分"老师说的"和"你说的"，
     * 还要在"这句你还没读对"时打个标记。只存文字的话，界面分不清这两件事。
     */
    suspend fun addMessage(sessionId: Long, m: Msg) {
        messages.insert(m.toEntity(sessionId))
        val count = messages.count(sessionId)
        val s = sessions.byId(sessionId) ?: return
        val p = m.previewOf()
        sessions.update(
            s.copy(
                updatedAt = System.currentTimeMillis(),
                messageCount = count,
                lastPreview = p.text ?: s.lastPreview,
                lastPreviewState = p.state ?: s.lastPreviewState,
            )
        )
    }

    /** 一次把内存里已有的消息全部落库（空会话刚被"点亮"时用） */
    suspend fun addMessages(sessionId: Long, list: List<Msg>) {
        if (list.isEmpty()) return
        messages.insertAll(list.map { it.toEntity(sessionId) })
        val count = messages.count(sessionId)
        val s = sessions.byId(sessionId) ?: return
        val last = list.lastOrNull { it.previewOf().text != null }?.previewOf()
        val text = last?.text ?: s.lastPreview
        val state = last?.state ?: s.lastPreviewState
        sessions.update(
            s.copy(
                updatedAt = System.currentTimeMillis(),
                messageCount = count,
                lastPreview = text,
                lastPreviewState = state,
            )
        )
    }

    suspend fun setRound(sessionId: Long, round: Int) {
        val s = sessions.byId(sessionId) ?: return
        if (s.roundCount == round) return
        sessions.update(s.copy(roundCount = round, updatedAt = System.currentTimeMillis()))
    }

    /** 回撤落库：删掉 seq 及之后的消息，列表预览退回剩下的最后一句 */
    suspend fun deleteMessagesFrom(sessionId: Long, seq: Long) {
        messages.deleteFrom(sessionId, seq)
        val count = messages.count(sessionId)
        val s = sessions.byId(sessionId) ?: return
        val last = messages.list(sessionId).lastOrNull { it.toMsg().previewOf().text != null }
            ?.toMsg()?.previewOf()
        sessions.update(
            s.copy(
                updatedAt = System.currentTimeMillis(),
                messageCount = count,
                lastPreview = last?.text ?: "",
                lastPreviewState = last?.state ?: PREVIEW_TUTOR,
            )
        )
    }

    suspend fun maxSeq(sessionId: Long): Long = messages.maxSeq(sessionId) ?: 0L

    suspend fun messagesOf(sessionId: Long): List<Msg> =
        messages.list(sessionId).map { it.toMsg() }

    // ---------------- 摘要 ----------------

    suspend fun saveSummary(sessionId: Long, json: String, upToSeq: Long) {
        val s = sessions.byId(sessionId) ?: return
        sessions.update(s.copy(summaryJson = json, summaryUpToSeq = upToSeq))
    }

    // ---------------- 用量 ----------------

    suspend fun logUsage(u: UsageLogEntity) {
        usages.insert(u)
        val s = sessions.byId(u.sessionId) ?: return
        sessions.update(
            s.copy(
                promptTokens = s.promptTokens + u.promptTokens,
                completionTokens = s.completionTokens + u.completionTokens,
                costCny = s.costCny + u.costCny,
            )
        )
    }

    suspend fun usageOf(sessionId: Long): List<UsageLogEntity> = usages.listForSession(sessionId)

    suspend fun usageAll(): List<UsageLogEntity> = usages.all()

    suspend fun clearUsage() {
        usages.clear()
    }

    // ---------------- 导出 ----------------

    suspend fun toMarkdown(sessionId: Long, teacherName: String): String {
        val s = sessions.byId(sessionId) ?: return ""
        val list = messages.list(sessionId)
        val df = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
        val who = teacherName.ifBlank { "老师" }
        val sb = StringBuilder()

        sb.append("# ").append(s.titleZh.ifBlank { s.category }).append("\n\n")
        sb.append(who).append(" · ").append(s.category)
        sb.append(" · ").append(df.format(Date(s.createdAt)))
        sb.append(" · 第 ").append(s.roundCount.coerceAtLeast(0) + 1).append(" 轮")
        if (s.promptTokens + s.completionTokens > 0) {
            sb.append(" · ").append(s.promptTokens + s.completionTokens).append(" tokens")
        }
        sb.append("\n\n")
        if (s.openingEn.isNotBlank()) {
            sb.append("> ").append(s.openingEn).append("\n>\n")
            sb.append("> ").append(s.openingZh).append("\n\n")
        }
        sb.append("---\n\n")

        for (e in list) {
            when (e.type) {
                Msg.Type.TUTOR.name -> {
                    sb.append("**").append(who).append("**：").append(e.en).append("\n\n")
                    if (e.zh.isNotBlank()) sb.append("*").append(e.zh).append("*\n\n")
                }
                Msg.Type.USER.name -> sb.append("**我**：").append(e.text).append("\n\n")
                Msg.Type.HEARD.name -> {
                    sb.append("> 我听到的是：「").append(e.text).append("」")
                    if (e.heardUncertain) sb.append("（不确定）")
                    sb.append("\n\n")
                }
                Msg.Type.CORRECTION.name -> {
                    // 整句中文时不能说"批改 N 处"：那句里没有一个英文位置可以"改"，
                    // 给的是整句说法。和卡片上的标题保持同一套判断。
                    val hanOnly = e.original.any { it.isHanChar() } &&
                        e.original.none { it.isAsciiLetterChar() }
                    if (hanOnly) {
                        sb.append("### 这句的英文说法\n\n")
                        sb.append("- 我说的：").append(e.original).append("\n")
                    } else {
                        sb.append("### 批改：").append(diffsOf(e.diffsJson).size).append(" 处可以更自然\n\n")
                        sb.append("- 原句：").append(e.original).append("\n")
                    }
                    sb.append("- 改成：**").append(e.corrected).append("**\n")
                    if (e.correctedZh.isNotBlank()) sb.append("- 翻译：").append(e.correctedZh).append("\n")
                    if (e.reason.isNotBlank()) sb.append("- 理由：").append(e.reason).append("\n")
                    sb.append("\n")
                }
                Msg.Type.BADGE.name -> sb.append("`").append(e.text).append("`\n\n")
            }
        }
        return sb.toString().trimEnd() + "\n"
    }

    companion object {
        const val PREVIEW_TUTOR = "tutor"
        const val PREVIEW_MINE = "mine"
        const val PREVIEW_PENDING = "pending"
        const val PREVIEW_PASSED = "passed"
        const val PREVIEW_SKIPPED = "skipped"
    }
}

/** 首页那一行的预览：文字可以为 null（表示这条不改变显示的文字，只改状态） */
private class Preview(val text: String?, val state: String?)

/**
 * 一条消息会怎样反映到首页。
 *
 * 规则对齐"最后一句是谁说的、卡在哪一步"：
 * - 老师说的 → 英文原句，不加前缀
 * - 我说的   → 加「你：」，等他看批改
 * - 批改卡   → 文字换成改后的句子，状态 mark 成待跟读
 * - 说对了 / 跳过 → 只改状态，文字保持改后那句
 */
private fun Msg.previewOf(): Preview = when (type) {
    Msg.Type.TUTOR -> Preview(en, EchoRepo.PREVIEW_TUTOR)
    Msg.Type.USER -> Preview(text, EchoRepo.PREVIEW_MINE)
    Msg.Type.CORRECTION -> Preview(corrected, EchoRepo.PREVIEW_PENDING)
    Msg.Type.BADGE -> when {
        badgeOk && text.startsWith("✓") -> Preview(null, EchoRepo.PREVIEW_PASSED)
        text.contains("跳过") -> Preview(null, EchoRepo.PREVIEW_SKIPPED)
        else -> Preview(null, null)
    }
    Msg.Type.HEARD -> Preview(null, null)
}

// ---------------- 转换 ----------------

private fun providerOf(topicId: String): String = when {
    topicId.startsWith("scene:") -> "scene"
    topicId.startsWith("web:") -> "web"
    topicId.startsWith("custom:") -> "custom"
    else -> "builtin"
}

private fun Msg.toEntity(sessionId: Long): MessageEntity = MessageEntity(
    sessionId = sessionId,
    seq = id,
    type = type.name,
    en = en,
    zh = zh,
    text = text,
    original = original,
    corrected = corrected,
    correctedZh = correctedZh,
    diffsJson = diffsToJson(diffs),
    reason = reason,
    badgeOk = badgeOk,
    heardUncertain = heardUncertain,
    tutorEn = if (type == Msg.Type.TUTOR) en else "",
    createdAt = System.currentTimeMillis(),
)

private fun MessageEntity.toMsg(): Msg = Msg(
    id = seq,
    type = runCatching { Msg.Type.valueOf(type) }.getOrDefault(Msg.Type.BADGE),
    en = en,
    zh = zh,
    text = text,
    original = original,
    corrected = corrected,
    correctedZh = correctedZh,
    diffs = diffsOf(diffsJson),
    reason = reason,
    badgeOk = badgeOk,
    heardUncertain = heardUncertain,
)

private fun diffsToJson(diffs: List<Diff>): String {    if (diffs.isEmpty()) return ""
    val arr = JSONArray()
    for (d in diffs) {
        arr.put(JSONObject().put("from", d.from).put("to", d.to))
    }
    return arr.toString()
}

private fun diffsOf(json: String): List<Diff> {
    if (json.isBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(json)
        val out = ArrayList<Diff>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val f = o.optString("from", "")
            val t = o.optString("to", "")
            if (f.isNotBlank() && t.isNotBlank()) out.add(Diff(f, t))
        }
        out
    }.getOrDefault(emptyList())
}

/** 汉字（含扩展 A 与「〇」）。导出时判断"这条批改是不是整句中文" */
private fun Char.isHanChar(): Boolean =
    this in '\u3400'..'\u4DBF' || this in '\u4E00'..'\u9FFF' || this == '\u3007'

private fun Char.isAsciiLetterChar(): Boolean = this in 'a'..'z' || this in 'A'..'Z'
