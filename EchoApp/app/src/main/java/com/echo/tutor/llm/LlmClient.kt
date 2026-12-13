package com.echo.tutor.llm

import com.echo.tutor.core.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class LlmException(message: String) : Exception(message)

/**
 * 唯一联网的组件。走 OpenAI 兼容协议，DeepSeek / 豆包方舟 / 任意网关都能用。
 *
 * 消息结构刻意分成三段：
 *   [system SYSTEM] [system pinned] [user 本轮]
 * 前两条在同一次压缩周期内逐字不变 → 命中上下文缓存。
 * 历史对话**仍然以文本形式塞在 user 里**，不拆成 assistant 轮次：
 * 拆了模型会模仿那些纯英文的 assistant 轮次，不输出 JSON 了。
 */
class LlmClient {

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    /**
     * 唯一的 URL 出口，顺手拦明文 http。
     *
     * 这个 App 允许用户填任意 OpenAI 兼容地址，所以**不做域名白名单**（那会把自建网关、
     * 第三方兼容服务全堵死），只强制 https：http 会让 API Key 和整段对话在链路上明文可读。
     */
    private fun endpoint(s: Settings, path: String): String {
        val base = s.apiBase.trim().trimEnd('/')
        if (!base.startsWith("https://", ignoreCase = true)) {
            throw LlmException(
                "接口地址必须以 https:// 开头（现在是「${base.take(40)}」）。" +
                    "明文 http 会让 API Key 和对话内容在链路上被读走，这次请求已拦下。"
            )
        }
        return base + path
    }

    /**
     * org.json 的坑：字段值是 JSON `null` 时，`optString` 会返回字符串 `"null"`，
     * 而不是默认值（只有"键不存在"才走默认值）。
     *
     * 流式响应里 `"delta":{"content":null}` 很常见——role 那一帧、usage 帧、
     * 带 reasoning 的模型的首帧都可能是 null。直接 optString 就会把 `null`
     * 当正文拼进老师的话里，屏幕上那一片 `nullnullnull…` 就是这么来的。
     */
    private fun JSONObject.text(key: String, fallback: String = ""): String =
        if (isNull(key)) fallback else optString(key, fallback)

    suspend fun opening(s: Settings, topic: Topic): OpeningResult = withContext(Dispatchers.IO) {
        val user = "话题：${topic.openingEn}\n学生水平：B1（能读能写，开口困难）\n用一个更口语的方式重新开场，或直接沿用这个话题。"
        val r = chat(s, Prompts.OPENING, user, temperature = 0.9)
        val o = parseObject(r.content)
        val en = o.text("en", topic.openingEn).ifBlank { topic.openingEn }
        val zh = o.text("zh", topic.openingZh).ifBlank { topic.openingZh }
        OpeningResult(en, zh, r.usage)
    }

    suspend fun analyze(
        s: Settings,
        pinned: String,
        history: List<Pair<String, String>>,
        utterance: String,
        /** 这句里夹了中文（想不起的词用中文顶上）。不算错，要给出完整英文让人跟读 */
        mixed: Boolean = false,
    ): AnalyzeResult = withContext(Dispatchers.IO) {
        val user = Prompts.analyzeUser(history, utterance, s.strictness, mixed)
        val r = chat(s, Prompts.SYSTEM, user, temperature = 0.4, pinned = pinned)
        val o = parseObject(r.content)

        val heard = o.text("heard", utterance).ifBlank { utterance }
        val corrected = o.text("corrected", heard).ifBlank { heard }
        val diffs = ArrayList<Diff>()
        o.optJSONArray("diffs")?.let { arr: JSONArray ->
            for (i in 0 until arr.length()) {
                val d = arr.optJSONObject(i) ?: continue
                val from = d.text("from")
                val to = d.text("to")
                if (from.isNotBlank() && to.isNotBlank()) diffs.add(Diff(from, to))
            }
        }
        // 夹中文的句子必进 must_fix：不然模型很可能判 ok，让用户带着中文蒙过去
        val rawVerdict = Verdict.parse(o.text("verdict", "ok"))
        val verdict = if (mixed && rawVerdict != Verdict.MUST_FIX) Verdict.MUST_FIX else rawVerdict

        AnalyzeResult(
            analysis = Analysis(
                verdict = verdict,
                heard = heard,
                corrected = corrected,
                correctedZh = o.text("corrected_zh"),
                diffs = if (verdict == Verdict.OK) emptyList() else diffs.take(2),
                reasonZh = o.text("reason_zh", if (verdict == Verdict.OK) "这句没问题" else ""),
                // 接话不再放在这里：批改要一次拿全（结构化 JSON 没法流式），
                // 接话单独走 replyStream，才能边生成边播。
                replyEn = "",
                replyZh = "",
            ),
            usage = r.usage,
        )
    }

    /**
     * 流式接话。返回完整文本（英文|||中文），每个增量通过 onDelta 抛出去。
     *
     * onDelta **在 IO 线程上调用**。调用方用 StateFlow 收就行（线程安全），
     * 但不要在回调里直接做需要主线程的事。
     */
    suspend fun replyStream(
        s: Settings,
        pinned: String,
        history: List<Pair<String, String>>,
        utterance: String,
        onDelta: (String) -> Unit,
    ): LlmResult = withContext(Dispatchers.IO) {
        if (!s.usable) throw LlmException("还没填 API Key")

        val body = JSONObject().apply {
            put("model", s.model)
            put("temperature", 0.7)
            put("stream", true)
            // 不加这个，流式响应里没有 usage，就没法记账
            put("stream_options", JSONObject().put("include_usage", true))
            put("messages", JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", Prompts.REPLY))
                if (pinned.isNotBlank()) {
                    put(JSONObject().put("role", "system").put("content", pinned))
                }
                put(
                    JSONObject().put("role", "user")
                        .put("content", Prompts.replyUser(history, utterance))
                )
            })
        }.toString()

        val url = endpoint(s, "/chat/completions")
        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer ${s.apiKey}")
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "text/event-stream")
            .post(body.toRequestBody(jsonType))
            .build()

        val sb = StringBuilder()
        var usage = Usage.ZERO

        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                val brief = resp.body?.string().orEmpty().take(200).replace("\n", " ")
                throw LlmException("接口返回 ${resp.code}：$brief")
            }
            val src = resp.body?.source() ?: throw LlmException("响应为空")
            while (true) {
                val line = src.readUtf8Line() ?: break
                if (line.isEmpty() || !line.startsWith("data:")) continue
                val payload = line.substring(5).trim()
                if (payload == "[DONE]") break
                val obj = runCatching { JSONObject(payload) }.getOrNull() ?: continue
                // usage 只在最后一个 chunk 出现（且 choices 为空数组）
                obj.optJSONObject("usage")?.let { usage = parseUsage(it) }
                val delta = obj.optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("delta")
                    ?.text("content")
                    .orEmpty()
                if (delta.isNotEmpty()) {
                    sb.append(delta)
                    onDelta(delta)
                }
            }
        }
        LlmResult(sb.toString(), usage)
    }

    /** 桌宠用：中文 → 自然英语 + 逐词对照 + 一个易错点 */
    suspend fun translate(s: Settings, chinese: String): TranslateResult? = withContext(Dispatchers.IO) {
        val r = runCatching {
            chat(s, Prompts.TRANSLATE, "我想说：$chinese", temperature = 0.4, maxTokens = 400)
        }.getOrNull() ?: return@withContext null
        val o = runCatching { parseObject(r.content) }.getOrNull() ?: return@withContext null
        val en = o.text("en").trim()
        if (en.isBlank()) return@withContext null
        TranslateResult(
            en = en,
            zh = o.text("zh", chinese),
            literal = o.text("literal"),
            tip = o.text("tip"),
            usage = r.usage,
        )
    }

    /**
     * 通用调用。摘要压缩也走这里。
     *
     * @param pinned 第二条 system 消息（L0-b），可为空
     * @param maxTokens 只限单步输出；schema 固定的摘要给 400 就够
     */
    suspend fun chat(
        s: Settings,
        system: String,
        user: String,
        temperature: Double = 0.4,
        pinned: String = "",
        maxTokens: Int = 0,
    ): LlmResult = withContext(Dispatchers.IO) {
        if (!s.usable) throw LlmException("还没填 API Key")

        val body = JSONObject().apply {
            put("model", s.model)
            put("temperature", temperature)
            put("stream", false)
            if (maxTokens > 0) put("max_tokens", maxTokens)
            put("messages", JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", system))
                if (pinned.isNotBlank()) {
                    put(JSONObject().put("role", "system").put("content", pinned))
                }
                put(JSONObject().put("role", "user").put("content", user))
            })
        }.toString()

        val url = endpoint(s, "/chat/completions")
        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer ${s.apiKey}")
            .addHeader("Content-Type", "application/json")
            .post(body.toRequestBody(jsonType))
            .build()

        http.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val brief = text.take(200).replace("\n", " ")
                throw LlmException("接口返回 ${resp.code}：$brief")
            }
            val obj = JSONObject(text)
            val choices = obj.optJSONArray("choices") ?: throw LlmException("返回里没有 choices")
            if (choices.length() == 0) throw LlmException("choices 为空")
            val msg = choices.getJSONObject(0).optJSONObject("message")
                ?: throw LlmException("缺少 message")
            LlmResult(msg.text("content"), parseUsage(obj.optJSONObject("usage")))
        }
    }

    /**
     * 云端语音合成。返回 WAV 字节（24 kHz / 单声道 / 16-bit），由调用方解码与缓存。
     *
     * 注意几个 API 事实：没有语速参数、没有 language 参数（按文本自动判断）、
     * 单次上限 10,000 计费字符（中文按 2 算）。
     */
    suspend fun tts(s: Settings, text: String, voice: String): ByteArray? = withContext(Dispatchers.IO) {
        if (!s.usable || text.isBlank()) return@withContext null
        val body = JSONObject().apply {
            put("text", text.take(900))
            put("voice_id", voice)
            put("format", "wav")
            put("filter_markdown", true)
        }.toString()

        val url = endpoint(s, "/tools/tts")
        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer ${s.apiKey}")
            .addHeader("Content-Type", "application/json")
            .post(body.toRequestBody(jsonType))
            .build()

        runCatching {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.bytes()
            }
        }.getOrNull()
    }

    /**
     * 带联网搜索的调用。
     *
     * 一个 `tools` 参数就够了 —— 搜索、抓页、拼接上下文全在服务端完成，
     * 客户端不写任何工具调用逻辑。声明联网工具后 temperature 会被服务端忽略，
     * 所以这里压根不传。
     */
    suspend fun chatWithWeb(s: Settings, system: String, user: String): WebChatResult = withContext(Dispatchers.IO) {
        if (!s.usable) throw LlmException("还没填 API Key")

        val body = JSONObject().apply {
            put("model", s.model)
            put("stream", false)
            put("thinking", JSONObject().put("type", "disabled"))
            put("tools", JSONArray().put(JSONObject().put("type", "deepseek_web_search")))
            put("messages", JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", system))
                put(JSONObject().put("role", "user").put("content", user))
            })
        }.toString()

        val url = endpoint(s, "/chat/completions")
        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer ${s.apiKey}")
            .addHeader("Content-Type", "application/json")
            .post(body.toRequestBody(jsonType))
            .build()

        http.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw LlmException("接口返回 ${resp.code}：${text.take(200).replace("\n", " ")}")
            }
            val obj = JSONObject(text)
            val choices = obj.optJSONArray("choices") ?: throw LlmException("返回里没有 choices")
            if (choices.length() == 0) throw LlmException("choices 为空")
            val msg = choices.getJSONObject(0).optJSONObject("message")
                ?: throw LlmException("缺少 message")

            var sourceUrl = ""
            var sourceTitle = ""
            val ann = msg.optJSONArray("annotations")
            if (ann != null && ann.length() > 0) {
                val c = ann.optJSONObject(0)?.optJSONObject("url_citation")
                if (c != null) {
                    sourceUrl = c.text("url")
                    sourceTitle = c.text("title")
                }
            }

            WebChatResult(
                content = msg.text("content"),
                sourceUrl = sourceUrl,
                sourceTitle = sourceTitle,
                usage = parseUsage(obj.optJSONObject("usage")),
            )
        }
    }

    private fun parseUsage(u: JSONObject?): Usage {
        if (u == null) return Usage.ZERO
        val prompt = u.optInt("prompt_tokens", 0)
        // 两种写法都见过：顶层 prompt_cache_hit_tokens，或 prompt_tokens_details.cached_tokens
        var cached = u.optInt("prompt_cache_hit_tokens", 0)
        if (cached == 0) {
            cached = u.optJSONObject("prompt_tokens_details")?.optInt("cached_tokens", 0) ?: 0
        }
        // 计费口径是 tool_search，不是 web_search_requests（后者含错误、只是展示用）
        val search = u.optJSONObject("server_tool_use")?.optInt("tool_search", 0) ?: 0
        return Usage(
            prompt = prompt,
            completion = u.optInt("completion_tokens", 0),
            cached = cached.coerceAtMost(prompt),
            searchCount = search,
        )
    }

    /** 模型偶尔会套 ```json 围栏，这里做一次宽松提取 */
    private fun parseObject(raw: String): JSONObject {
        val text = raw.trim()
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) throw LlmException("模型没有返回 JSON：${text.take(120)}")
        return runCatching { JSONObject(text.substring(start, end + 1)) }
            .getOrElse { throw LlmException("JSON 解析失败：${text.take(120)}") }
    }
}

