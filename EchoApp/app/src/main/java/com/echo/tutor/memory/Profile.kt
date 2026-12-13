package com.echo.tutor.memory

import android.content.Context
import com.echo.tutor.core.Settings
import com.echo.tutor.data.EchoDb
import com.echo.tutor.data.TeacherProfileEntity
import com.echo.tutor.llm.Diff
import com.echo.tutor.llm.LlmClient
import com.echo.tutor.llm.Prompts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** 一条"常犯错误"。label 为空表示还没被归并成人类能看懂的说法 */
data class ErrorPattern(
    val key: String,
    val label: String = "",
    val count: Int = 1,
    val missCount: Int = 0,
    val lastSeen: Long = 0,
    val samples: List<String> = emptyList(),
)

/**
 * L3 老师对学生的印象。**每位老师一份**。
 *
 * 为什么必须分开：Mike 那边你老漏三单 -s，Stella 那边不该拿这个说你，她没教过你这条。
 * 记忆隔离不是洁癖，是让"换老师"这件事真的成立——否则所有老师共用一个脑子，
 * 换老师就只是换了个头像。
 *
 * 压缩（这是"记忆不能无限长"的落地点）：
 * 1. 条目上限 12 组，按出现次数排序，超了挤掉末尾；
 * 2. 连续 5 次会话没再犯的错误，计数减半，减到 0 归进"已改正"；
 * 3. 散乱的 from→to 归并成"三单漏 -s"这种人话，一次小调用；
 * 4. 聊过的话题只留最近 12 条。
 *
 * 前三件都是本地机械运算（零成本），只有第 3 件要花钱。
 */
class ProfileStore(ctx: Context, private val llm: LlmClient) {

    private val dao = EchoDb.get(ctx).teacherProfiles()

    suspend fun load(teacherId: Long): TeacherProfileEntity =
        dao.get(teacherId) ?: TeacherProfileEntity(teacherId = teacherId)

    suspend fun patterns(teacherId: Long): List<ErrorPattern> {
        val list = parse(load(teacherId).errorsJson)
        return list.sortedWith(compareByDescending<ErrorPattern> { it.count }.thenByDescending { it.lastSeen })
    }

    suspend fun mastered(teacherId: Long): List<String> =
        parseStrings(load(teacherId).masteredJson)

    suspend fun topics(teacherId: Long): List<String> =
        parseStrings(load(teacherId).topicsJson)

    /**
     * 机械统计。**零成本**——只是给 diff 计数。
     *
     * 归一化规则（决定画像准不准）：
     * - 小写、去首尾标点
     * - 只在都非空、长度合理时记，过滤掉识别噪声
     * - 同一个 "from -> to" 配对累加
     */
    suspend fun recordDiffs(teacherId: Long, diffs: List<Diff>, originalSentence: String) {
        if (diffs.isEmpty()) return
        val row = load(teacherId)
        val list = parse(row.errorsJson).toMutableList()
        val now = System.currentTimeMillis()

        for (d in diffs) {
            val from = d.from.trim().lowercase().trim('.', ',', '!', '?', '"', '\'')
            val to = d.to.trim().lowercase().trim('.', ',', '!', '?', '"', '\'')
            if (from.isBlank() || to.isBlank() || from == to) continue
            if (from.length > 30 || to.length > 30) continue

            val key = "$from -> $to"
            val idx = list.indexOfFirst { it.key == key }
            if (idx >= 0) {
                val old = list[idx]
                val samples = (old.samples + originalSentence.take(80)).distinct().take(2)
                list[idx] = old.copy(count = old.count + 1, lastSeen = now, samples = samples)
            } else {
                list.add(
                    ErrorPattern(
                        key = key,
                        count = 1,
                        lastSeen = now,
                        samples = listOf(originalSentence.take(80)),
                    )
                )
            }
        }

        // 压缩第一层：只留 12 组。留多了既塞不进上下文，也没人看得完
        val trimmed = list.sortedByDescending { it.count }.take(MAX_PATTERNS)
        dao.upsert(row.copy(errorsJson = toJson(trimmed), updatedAt = now, totalRounds = row.totalRounds))
    }

    /** 记下"跟这位老师聊过这个话题"，最多 12 条，最旧的挤掉 */
    suspend fun recordTopic(teacherId: Long, title: String) {
        val t = title.trim()
        if (t.isBlank()) return
        val row = load(teacherId)
        val list = parseStrings(row.topicsJson).filter { it != t }
        val next = (listOf(t) + list).take(MAX_TOPICS)
        dao.upsert(row.copy(topicsJson = JSONArray(next).toString(), updatedAt = System.currentTimeMillis()))
    }

    /**
     * 一次会话结束时调：这轮没再犯的错误，missCount +1；
     * 连续 5 次没犯就减半，减到 0 归到"已改正"。
     * 不衰减的话，早期错误会永远占着前几名，画像就废了。
     */
    suspend fun endSession(teacherId: Long, sessionStart: Long) {
        val row = load(teacherId)
        val list = parse(row.errorsJson).toMutableList()
        val mastered = parseStrings(row.masteredJson).toMutableList()
        val now = System.currentTimeMillis()

        for (i in list.indices) {
            val p = list[i]
            if (p.lastSeen >= sessionStart) {
                if (p.missCount > 0) list[i] = p.copy(missCount = 0)
                continue
            }
            val miss = p.missCount + 1
            if (miss >= 5) {
                val half = p.count / 2
                if (half <= 0) {
                    mastered.add(p.label.ifBlank { p.key })
                    list[i] = p.copy(count = 0)
                } else {
                    list[i] = p.copy(count = half, missCount = 0)
                }
            } else {
                list[i] = p.copy(missCount = miss)
            }
        }

        val kept = list.filter { it.count > 0 }.sortedByDescending { it.count }.take(MAX_PATTERNS)
        dao.upsert(
            row.copy(
                errorsJson = toJson(kept),
                masteredJson = JSONArray(mastered.distinct().take(MAX_MASTERED)).toString(),
                updatedAt = now,
                totalSessions = row.totalSessions + 1,
            )
        )
    }

    /** 画像提示：注入 system 的那几行。只用这位老师自己的记录 */
    suspend fun hint(teacherId: Long): String {
        val top = patterns(teacherId).filter { it.count >= 2 }.take(3)
        if (top.isEmpty()) return ""
        return buildString {
            append("【你以前带过这个学生，记得这些】\n")
            append(top.joinToString("；") { p -> (p.label.ifBlank { p.key }) + "（" + p.count + " 次）" })
            append("\n这次又犯同一个错 → diffs 优先给这一处；这次改对了 → verdict 给 ok，")
            append("并在 reason_zh 里点一句「这次对了」。没犯就别提，更不要提别人教过什么。")
        }
    }

    /**
     * 把散乱的 "from -> to" 归并成"三单漏 -s"这种人话。一次小调用，约 0.001 元。
     * 只处理还没标签的，且至少出现 2 次的。
     */
    suspend fun mergeLabels(teacherId: Long, settings: Settings): Boolean = withContext(Dispatchers.IO) {
        if (!settings.usable) return@withContext false
        val row = load(teacherId)
        val list = parse(row.errorsJson)
        val pending = list.filter { it.label.isBlank() && it.count >= 2 }.take(14)
        if (pending.isEmpty()) return@withContext false

        val input = JSONArray().apply {
            for (p in pending) {
                val parts = p.key.split(" -> ", limit = 2)
                if (parts.size == 2) {
                    put(JSONObject().put("from", parts[0]).put("to", parts[1]))
                }
            }
        }.toString()

        val r = runCatching {
            llm.chat(
                s = settings,
                system = Prompts.PROFILE_MERGE,
                user = input,
                temperature = 0.2,
                maxTokens = 600,
            )
        }.getOrNull() ?: return@withContext false

        val json = extract(r.content) ?: return@withContext false
        val groups = runCatching { JSONObject(json).optJSONArray("groups") }.getOrNull()
            ?: return@withContext false

        // label -> 该组覆盖的 key 集合
        val labelByKey = HashMap<String, String>()
        for (i in 0 until groups.length()) {
            val g = groups.optJSONObject(i) ?: continue
            val label = g.optString("label", "").trim()
            if (label.isBlank()) continue
            val items = g.optJSONArray("items") ?: continue
            for (j in 0 until items.length()) {
                val raw = items.optString(j, "").trim()
                // 模型可能把箭头写成 -> 或 →
                val norm = raw.replace("→", "->").replace(" - >", " -> ").trim()
                if (norm.isNotBlank()) labelByKey[norm] = label
            }
        }
        if (labelByKey.isEmpty()) return@withContext false

        val updated = list.map { p ->
            val label = labelByKey[p.key] ?: labelByKey[p.key.replace(" -> ", "->")] ?: p.label
            p.copy(label = label)
        }
        // 归并之后可能有几组被贴上同一个标签，合并成一组，这才叫"压缩"
        val merged = mergeByLabel(updated)
        dao.upsert(row.copy(errorsJson = toJson(merged), updatedAt = System.currentTimeMillis()))
        true
    }

    /** 同一个 label 的多条错误合成一条，计数相加 */
    private fun mergeByLabel(list: List<ErrorPattern>): List<ErrorPattern> {
        val out = ArrayList<ErrorPattern>(list.size)
        for (p in list) {
            if (p.label.isBlank()) {
                out.add(p)
                continue
            }
            val idx = out.indexOfFirst { it.label == p.label }
            if (idx < 0) {
                out.add(p)
            } else {
                val old = out[idx]
                out[idx] = old.copy(
                    key = old.key,
                    count = old.count + p.count,
                    lastSeen = maxOf(old.lastSeen, p.lastSeen),
                    samples = (old.samples + p.samples).distinct().take(2),
                )
            }
        }
        return out.sortedByDescending { it.count }.take(MAX_PATTERNS)
    }

    suspend fun clear(teacherId: Long) {
        dao.clear(teacherId)
    }

    suspend fun clearAll() {
        dao.clearAll()
    }

    // ---------------- JSON ----------------

    private fun parse(json: String): List<ErrorPattern> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            val out = ArrayList<ErrorPattern>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val key = o.optString("key", "")
                if (key.isBlank()) continue
                out.add(
                    ErrorPattern(
                        key = key,
                        label = o.optString("label", ""),
                        count = o.optInt("count", 1),
                        missCount = o.optInt("missCount", 0),
                        lastSeen = o.optLong("lastSeen", 0),
                        samples = o.optJSONArray("samples")?.let { a ->
                            (0 until a.length()).map { a.optString(it, "") }.filter { it.isNotBlank() }
                        } ?: emptyList(),
                    )
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun toJson(list: List<ErrorPattern>): String {
        val arr = JSONArray()
        for (p in list) {
            arr.put(
                JSONObject()
                    .put("key", p.key)
                    .put("label", p.label)
                    .put("count", p.count)
                    .put("missCount", p.missCount)
                    .put("lastSeen", p.lastSeen)
                    .put("samples", JSONArray(p.samples))
            )
        }
        return arr.toString()
    }

    private fun parseStrings(json: String): List<String> = runCatching {
        val arr = JSONArray(json)
        (0 until arr.length()).map { arr.optString(it, "") }.filter { it.isNotBlank() }
    }.getOrDefault(emptyList())

    private fun extract(raw: String): String? {
        val t = raw.trim()
        val s = t.indexOf('{')
        val e = t.lastIndexOf('}')
        return if (s >= 0 && e > s) t.substring(s, e + 1) else null
    }

    companion object {
        /** 常犯错误最多留 12 组：再多既塞不进上下文，也没人看得完 */
        const val MAX_PATTERNS = 12
        const val MAX_MASTERED = 20
        const val MAX_TOPICS = 12
    }
}
