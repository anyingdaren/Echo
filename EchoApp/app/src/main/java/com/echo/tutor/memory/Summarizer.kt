package com.echo.tutor.memory

import com.echo.tutor.core.Settings
import com.echo.tutor.llm.LlmClient
import com.echo.tutor.llm.Usage

/**
 * L1 摘要的压缩器。
 *
 * 三条设计约束，都是踩过的坑：
 * 1. **增量**：把「旧摘要 + 被淘汰的那批轮次」压成新摘要，不是每次重压全部历史
 *    （否则聊到 50 轮时，第 50 次压缩要处理前 49 轮，总成本是平方级）。
 * 2. **异步**：在 finishTurn() 之后起后台协程，用户永远不等它。
 * 3. **失败不致命**：解析失败就返回 null，调用方保留旧摘要，下一轮再试。
 */
class Summarizer(private val llm: LlmClient) {

    data class Compressed(val summary: Summary, val usage: Usage)

    suspend fun compress(
        s: Settings,
        old: Summary,
        turns: List<Pair<String, String>>,
    ): Compressed? {
        if (turns.isEmpty()) return null

        val convo = turns.joinToString("\n") { (who, text) -> "$who: $text" }
        val user = buildString {
            if (!old.isEmpty) {
                append("已有摘要（更早的对话）：\n")
                append(old.toJson())
                append("\n\n")
            } else {
                append("还没有摘要，这是第一次压缩。\n\n")
            }
            append("要并入摘要的对话：\n")
            append(convo)
            append("\n\n把上面这些合并成一份新的摘要，只输出 JSON。")
        }

        val r = runCatching {
            llm.chat(s, SYSTEM, user, temperature = 0.2, maxTokens = 500)
        }.getOrNull() ?: return null

        val summary = Summary.fromJson(extractJson(r.content)) ?: return null
        return Compressed(summary, r.usage)
    }

    /** 模型偶尔套 ```json 围栏，宽松提取一次 */
    private fun extractJson(raw: String): String {
        val t = raw.trim()
        val start = t.indexOf('{')
        val end = t.lastIndexOf('}')
        return if (start >= 0 && end > start) t.substring(start, end + 1) else t
    }

    companion object {
        /**
         * 摘要提示词。两处硬约束是防"摘要说谎"的关键：
         * - 只写已经发生并确认的事，不许把打算做的写成做过了
         * - open 只写明确的遗留任务，没有就空数组
         */
        val SYSTEM: String = """
你在维护一段英语口语课的对话摘要。把输入压缩成结构化 JSON，供之后的对话接着往下聊。

【规则，必须严格遵守】
1. covered 只能写**已经发生并且已经确认**的事。计划中、打算做的，不算。
2. open 只能写**明确还没完成的**：还没谈到的分支、答应了要做但没做的事。没有就写空数组 []。
3. 绝对不许把 open 里的东西写进 covered。
4. errors 只写学生在这一批对话里**真的犯过**的错误，用中文短语描述（如"三单漏 -s"），最多 5 条。
5. 每条数组元素不超过 20 个字，不要写完整句子。
6. 场景和角色要靠上下文推断，不要编造。

【输出】只输出 JSON，不要解释，不要 markdown 代码块：
{"scene":"一句话说清在聊什么","user_role":"学生演谁","ai_role":"老师演谁","covered":["..."],"open":["..."],"user_level":"一句学生水平判断","errors":["..."],"vocab":["..."]}
""".trimIndent()
    }
}
