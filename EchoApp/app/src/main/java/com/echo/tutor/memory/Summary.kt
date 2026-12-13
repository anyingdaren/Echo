package com.echo.tutor.memory

import org.json.JSONArray
import org.json.JSONObject

/**
 * L1 摘要层。
 *
 * 刻意用**结构化字段**而不是一段自由散文：
 * 散文容易把"打算做"写成"已完成"，而且漏了哪个字段根本看不出来。
 * [open] 是最关键的一个 —— 只写"发生过什么"不写"还剩什么"，AI 会带着话题原地打转。
 */
data class Summary(
    val scene: String = "",
    val userRole: String = "",
    val aiRole: String = "",
    val covered: List<String> = emptyList(),
    val open: List<String> = emptyList(),
    val userLevel: String = "",
    val errors: List<String> = emptyList(),
    val vocab: List<String> = emptyList(),
) {

    val isEmpty: Boolean
        get() = scene.isBlank() && covered.isEmpty() && open.isEmpty() && errors.isEmpty()

    fun toJson(): String {
        val o = JSONObject()
        o.put("scene", scene)
        o.put("user_role", userRole)
        o.put("ai_role", aiRole)
        o.put("covered", JSONArray(covered))
        o.put("open", JSONArray(open))
        o.put("user_level", userLevel)
        o.put("errors", JSONArray(errors))
        o.put("vocab", JSONArray(vocab))
        return o.toString()
    }

    /** 注入 L0 的那一段文本。会话刚开始时返回空串，不占 token。 */
    fun toPrompt(): String {
        if (isEmpty) return ""
        val sb = StringBuilder()
        sb.append("【前面已经聊过（这是摘要，不是原文）】\n")
        if (scene.isNotBlank()) {
            sb.append("场景：").append(scene)
            val roles = buildList {
                if (userRole.isNotBlank()) add("你=" + userRole)
                if (aiRole.isNotBlank()) add("老师=" + aiRole)
            }
            if (roles.isNotEmpty()) sb.append("（").append(roles.joinToString("，")).append("）")
            sb.append('\n')
        }
        if (covered.isNotEmpty()) sb.append("已谈到：").append(covered.joinToString("；")).append('\n')
        if (open.isNotEmpty()) sb.append("还没谈到：").append(open.joinToString("；")).append('\n')
        if (userLevel.isNotBlank()) sb.append("学生水平：").append(userLevel).append('\n')
        if (errors.isNotEmpty()) sb.append("这批对话里他犯过：").append(errors.joinToString("；")).append('\n')
        if (vocab.isNotEmpty()) sb.append("用到的词：").append(vocab.joinToString("，")).append('\n')
        return sb.toString().trimEnd()
    }

    companion object {
        val EMPTY = Summary()

        fun fromJson(s: String): Summary? {
            if (s.isBlank()) return null
            return runCatching {
                val o = JSONObject(s)
                Summary(
                    scene = o.optString("scene", ""),
                    userRole = o.optString("user_role", ""),
                    aiRole = o.optString("ai_role", ""),
                    covered = o.strings("covered"),
                    open = o.strings("open"),
                    userLevel = o.optString("user_level", ""),
                    errors = o.strings("errors"),
                    vocab = o.strings("vocab"),
                )
            }.getOrNull()
        }

        private fun JSONObject.strings(key: String): List<String> {
            val arr = optJSONArray(key) ?: return emptyList()
            val out = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                val v = arr.optString(i, "").trim()
                if (v.isNotEmpty()) out.add(v)
            }
            return out
        }
    }
}

/**
 * 粗略 token 估算。不引 tokenizer：
 * 为了 5 MB 依赖和每次几千次的调用开销，换来的是"估算"——不值。
 * 英文约 4 字符/token，中日韩字符约 1.5 字符/token。
 */
object TokenEstimator {

    fun estimate(text: String): Int {
        if (text.isEmpty()) return 0
        var cjk = 0
        var other = 0
        for (ch in text) {
            val c = ch.code
            if (c in 0x3040..0x30FF || c in 0x4E00..0x9FFF || c in 0xAC00..0xD7AF) {
                cjk++
            } else if (c < 0x80) {
                other++
            } else if (c in 0x3000..0x303F || c in 0xFF00..0xFFEF) {
                cjk++
            } else {
                other += 2 // 拉丁扩展、emoji 之类，按两个字符算
            }
        }
        return cjk * 2 / 3 + other / 4
    }

    fun estimateTurns(turns: List<Pair<String, String>>): Int =
        turns.sumOf { estimate(it.first) + estimate(it.second) }
}
