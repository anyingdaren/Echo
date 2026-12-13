package com.echo.tutor.session

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.echo.tutor.asr.AsrEngine
import com.echo.tutor.audio.Player
import com.echo.tutor.audio.VoiceLoop
import com.echo.tutor.core.Config
import com.echo.tutor.core.Guard
import com.echo.tutor.core.ModelManager
import com.echo.tutor.core.Settings
import com.echo.tutor.data.EchoRepo
import com.echo.tutor.data.SessionEntity
import com.echo.tutor.data.UsageLogEntity
import com.echo.tutor.llm.Analysis
import com.echo.tutor.llm.LlmClient
import com.echo.tutor.llm.Msg
import com.echo.tutor.llm.Pricing
import com.echo.tutor.llm.Prompts
import com.echo.tutor.llm.Topic
import com.echo.tutor.llm.Usage
import com.echo.tutor.llm.Verdict
import com.echo.tutor.memory.ProfileStore
import com.echo.tutor.memory.Summarizer
import com.echo.tutor.memory.Summary
import com.echo.tutor.memory.TokenEstimator
import com.echo.tutor.topic.BuiltinProvider
import com.echo.tutor.topic.CustomProvider
import com.echo.tutor.topic.SceneProvider
import com.echo.tutor.topic.WebProvider
import com.echo.tutor.tts.SpeechQueue
import com.echo.tutor.tts.VoiceManager
import com.echo.tutor.tts.VoiceOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig

enum class Boot { CHECKING, EXTRACTING, LOADING, NEED_MODELS, NEED_KEY, READY, ERROR }

enum class Phase {
    IDLE,          // 等用户说话
    RECORDING,     // 正在录
    WORKING,       // 识别 / 分析中
    REVIEW,        // 展示批改卡，等用户选
    DEMOING,       // 播放示范
    REPEATING,     // 等用户复述
    TUTOR_SPEAKING // 老师说话中
}

/** 统计面板的数据。token 是接口硬数据，金额只是估算 */
data class UsageStats(
    val prompt: Int = 0,
    val completion: Int = 0,
    val cached: Int = 0,
    val search: Int = 0,
    val ttsChars: Int = 0,
    val cost: Double = 0.0,
    val calls: Int = 0,
) {
    val total: Int get() = prompt + completion
    val cacheHitRate: Double get() = if (prompt <= 0) 0.0 else cached.toDouble() / prompt
}

/** 学习档案页一次性要的数据 */
/** 学习档案里"哪位老师贡献了多少"。档案是综合视角，但要能看出是谁陪出来的 */
data class TeacherSlice(
    val teacherId: Long,
    val name: String,
    val avatarKey: String,
    val rounds: Int = 0,
    val patterns: Int = 0,
)

/**
 * 学习档案的一次性快照。
 *
 * v0.8 起这是**多老师汇总**：老师各自记各自的（互不干扰），但档案页给用户看的是
 * 「这段时间我总共练了多少、常犯什么」。分老师看是为了"换老师真的换了个人"，
 * 汇总看是为了"我到底进步了没有"——这两件事不矛盾。
 */
data class ProfileView(
    val patterns: List<com.echo.tutor.memory.ErrorPattern> = emptyList(),
    val mastered: List<String> = emptyList(),
    /** 我说过的英文句数 */
    val totalRounds: Int = 0,
    /** 打开过多少条会话 */
    val totalSessions: Int = 0,
    /** 练过多少天 */
    val activeDays: Int = 0,
    /** 当前连续天数 */
    val streak: Int = 0,
    /** 历史最长连续天数 */
    val bestStreak: Int = 0,
    val teachers: List<TeacherSlice> = emptyList(),
    /** 热力图：每天说了几句 */
    val dayCounts: List<com.echo.tutor.data.DayCount> = emptyList(),
    /** 按天记录的批改，新的在前 */
    val logs: List<com.echo.tutor.data.PracticeRow> = emptyList(),
)

data class UiState(
    val boot: Boot = Boot.CHECKING,
    val percent: Int = 0,
    val label: String = "",
    val error: String? = null,
    val messages: List<Msg> = emptyList(),
    val phase: Phase = Phase.IDLE,
    val topicName: String = "",
    val topicCategory: String = "",
    val topicTitle: String = "",
    val pending: Analysis? = null,
    val repeatCount: Int = 0,
    val hasDemo: Boolean = false,
    val micLevel: Float = 0f,
    val settings: Settings = Settings(),
    val round: Int = 0,
    /** null = 还没有落库的空会话（第一条消息产生时才建） */
    val sessionId: Long? = null,
    val summarizing: Boolean = false,
    /** 音色下载进度：id -> 0..100，正在下载的才会出现 */
    val downloadPct: Map<String, Int> = emptyMap(),
    val readyVoices: Set<String> = emptySet(),
    val busyTopic: Boolean = false,

    // ---- 连续对话 ----
    /** 常开麦克风模式 */
    val listening: Boolean = false,
    /** 用户正在说的话（边听边出的字，未定稿） */
    val liveText: String = "",
    /** 麦克风此刻真的听见声音了（不是"开着"）。UI 用它显示"正在听…" */
    val micHot: Boolean = false,
    /** 老师正在流式生成的英文 */
    val replyText: String = "",
    /** 老师这句的中文（`|||` 之后的部分） */
    val replyZh: String = "",
    val replying: Boolean = false,

    // ---- 当前这位老师 ----
    /** 这次会话是哪位老师的。0 = 还没选 */
    val teacherId: Long = 0,
    val teacherName: String = "",
    val teacherAccent: String = "",
    val teacherAvatarKey: String = "mike",
)

class SessionEngine(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(UiState(settings = Config.load(app)))
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val ctx = app.applicationContext
    private val llm = LlmClient()
    private val summarizer = Summarizer(llm)
    private val repo = EchoRepo(ctx)
    private val profileStore = ProfileStore(ctx, llm)
    private val voices = VoiceManager(ctx)
    private val player = Player()

    /** 按句合成播放队列：流式文字一出一句就排一句 */
    private val speech = SpeechQueue(viewModelScope, player, voices) { effectiveSettings() }

    /** 常开麦克风 + 自动断句 */
    private val loop = VoiceLoop(
        onLevel = { lv ->
            // 只在真的听的时候往 state 里写，否则待机时每 100ms 一次重组白耗电
            if (_state.value.listening) _state.value = _state.value.copy(micLevel = lv)
        },
        onPartial = { samples -> previewPartial(samples) },
        onUtterance = { samples -> onUtterance(samples) },
        onSpeech = { active ->
            if (_state.value.listening) _state.value = _state.value.copy(micHot = active)
        },
        onEmpty = {
            if (_state.value.listening) pushBadge("没听到声音，说一句再点「说完了」", false)
        },
    )

    private val builtin = BuiltinProvider()
    private val scenes = SceneProvider()
    private val web = WebProvider(llm)
    private val custom = CustomProvider(llm)

    /** 首页的数据源 */
    val sessions: StateFlow<List<SessionEntity>> = repo.sessionList
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 通讯录：有哪几位老师 */
    val teachers: StateFlow<List<com.echo.tutor.data.TeacherEntity>> = repo.teacherList
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var asr: AsrEngine? = null

    /** Silero VAD（开口判定）。null 时 VoiceLoop 回退能量门控 */
    private var vad: Vad? = null

    private var topic: Topic? = null
    /** 当前这位老师。音色、语速、严格度、记忆都跟着他走 */
    private var teacher: com.echo.tutor.data.TeacherEntity? = null
    private val history = ArrayList<Pair<String, String>>()
    private var lastTutorEn: String = ""
    private var awaitingRepeat = false

    /** 当前示范读完后的去向：true=跟读闸门，false=直接接话（v0.9.7 小毛病档） */
    private var demoThenRepeat = true
    private var msgId = 0L

    /** 上一句定稿的识别结果，复述通过后用它去接话 */
    private var lastUtterance: String = ""

    /** 流式接话的累积缓冲，以及"已经送去 TTS 的英文长度" */
    private val replyBuf = StringBuilder()
    private var spokenUpTo = 0

    /** 在途的老师回复。进桌宠时要把它作废，否则半截回复会插进翻译流程 */
    private var replyJob: kotlinx.coroutines.Job? = null
    /** 每次开一轮接话 +1；回来晚了的流式回调看到号不对就自己退出 */
    private var replyGen = 0
    /** 每轮识别 +1；进桌宠时 +1，把在途的"主对话识别"作废 */
    private var turnGen = 0

    /** 增量预览识别：正在跑就别再起一个，模型扛不住并发 */
    private var previewJob: kotlinx.coroutines.Job? = null

    private var sessionId: Long? = null
    private var sessionStart: Long = 0
    private var currentSummary: Summary = Summary.EMPTY
    private var compressedUpTo: Int = 0
    private var pendingOpeningUsage: Usage? = null
    /** 画像提示缓存，避免每轮都读库。换了老师要重新算 */
    private var profileHint: String = ""
    /** 首次进入只播一次预设，别在每次重组时重复插数据 */
    private var firstRunDone = false

    init {
        boot()
    }

    // ---------------- 启动 ----------------

    fun boot() {
        val s = _state.value
        if (!ModelManager.hasBundledModels(ctx)) {
            _state.value = s.copy(boot = Boot.NEED_MODELS, error = null)
            return
        }
        if (ModelManager.isReady(ctx)) {
            loadEngines()
        } else {
            extractModels()
        }
    }

    private fun extractModels() {
        _state.value = _state.value.copy(boot = Boot.EXTRACTING, percent = 0, error = null)
        viewModelScope.launch {
            runCatching {
                ModelManager.ensure(ctx) { p, label ->
                    _state.value = _state.value.copy(percent = p, label = label)
                }
            }.onSuccess {
                loadEngines()
            }.onFailure { e ->
                _state.value = _state.value.copy(
                    boot = Boot.ERROR,
                    error = "准备模型失败：${e.message}"
                )
            }
        }
    }

    private fun loadEngines() {
        _state.value = _state.value.copy(boot = Boot.LOADING, label = "正在加载语音模型…")
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                runCatching {
                    val dir = ModelManager.dir(ctx)
                    asr = AsrEngine(File(dir, "sensevoice"))
                    // Silero VAD：开口判定用模型概率，不再用能量阈值。
                    // 资产缺失/初始化失败就 null，VoiceLoop 自动回退能量门控
                    vad = runCatching {
                        val vf = File(dir, "silero_vad.onnx")
                        if (!vf.exists()) null
                        else Vad(
                            config = VadModelConfig(
                                sileroVadModelConfig = SileroVadModelConfig(
                                    model = vf.absolutePath,
                                    threshold = 0.5f,
                                    minSilenceDuration = 0.8f,
                                    minSpeechDuration = 0.25f,
                                    windowSize = 512,
                                    maxSpeechDuration = 60f,
                                ),
                                sampleRate = 16000,
                                numThreads = 1,
                                provider = "cpu",
                            )
                        )
                    }.getOrNull()
                    loop.vad = vad
                    // TTS 不在这里建：四音色里只有一个是活的，按需加载，启动更快
                }
            }
            result.onSuccess {
                android.util.Log.i("EchoBoot", "silero vad ready=${vad != null}")
                val s = _state.value
                _state.value = s.copy(
                    boot = if (s.settings.usable) Boot.READY else Boot.NEED_KEY,
                    label = "",
                    hasDemo = File(ModelManager.dir(ctx), "piper/model.onnx").exists(),
                    readyVoices = computeReadyVoices(s.settings),
                )
                refreshProfileHint()
            }.onFailure { e ->
                _state.value = _state.value.copy(
                    boot = Boot.ERROR,
                    error = "模型加载失败：${e.message}"
                )
            }
        }
    }

    fun saveSettings(s: Settings) {
        Config.save(ctx, s)
        val boot = if (s.usable && asr != null) Boot.READY else Boot.NEED_KEY
        _state.value = _state.value.copy(
            settings = s,
            boot = boot,
            readyVoices = computeReadyVoices(s),
        )
        refreshProfileHint()
    }

    /**
     * 真正用于这轮对话的设置 = 全局设置 + 当前老师的覆盖项。
     *
     * 为什么不直接把老师的音色写回全局 settings：那样"换老师"会污染用户自己设的默认值，
     * 加一个自定义老师之后再删掉，音色就永远回不去了。这里每次现算，谁都不改谁。
     */
    private fun effectiveSettings(): Settings {
        val s = _state.value.settings
        val t = teacher ?: return s
        return s.copy(
            // 旧库里可能还存着 cloud:*，这里折成本地音色（只影响本次对话，不回写全局）
            voiceId = com.echo.tutor.tts.VoiceManager.normalize(t.voiceId),
            voiceSpeed = t.speed,
            strictness = t.strictness,
        )
    }

    /**
     * 不填 Key 先进来。
     *
     * 唯一目的：让第一周能验证「录音 → 识别」这条链路。此时：
     * - 老师开场用预置话题文案（opening 失败后自动兜底）
     * - 识别照常工作，气泡里能看到识别结果
     * - 分析那一步会失败，只提示"没填 Key"
     * 这样不用花一分钱 API 费用，就能数清楚「20 句里几句被听错」。
     */
    fun skipKeyForNow() {
        if (asr == null) return
        _state.value = _state.value.copy(boot = Boot.READY)
    }

    fun testConnection(onResult: (Boolean, String) -> Unit) {
        val s = _state.value.settings
        viewModelScope.launch {
            val r = runCatching {
                llm.chat(s, "你是连通性测试。", "只回复 OK 两个字母。", temperature = 0.0, maxTokens = 8)
            }
            r.onSuccess { onResult(true, "连接正常，模型：${s.model}") }
                .onFailure { e -> onResult(false, e.message ?: "连接失败") }
        }
    }

    // ---------------- 音色 ----------------

    fun voiceOptions(): List<VoiceOption> = voices.options()

    fun isVoiceReady(id: String): Boolean = voices.isReady(id)

    fun voiceDownloadedBytes(id: String): Long = voices.downloadedBytes(id)

    fun downloadVoice(id: String) {
        if (_state.value.downloadPct.containsKey(id)) return
        _state.value = _state.value.copy(downloadPct = _state.value.downloadPct + (id to 0))
        viewModelScope.launch {
            val ok = voices.download(id) { pct ->
                _state.value = _state.value.copy(
                    downloadPct = _state.value.downloadPct + (id to pct)
                )
            }
            val pctMap = _state.value.downloadPct - id
            _state.value = _state.value.copy(
                downloadPct = pctMap,
                readyVoices = computeReadyVoices(_state.value.settings),
            )
            if (!ok) {
                pushBadge("音色下载失败，检查网络后重试", false)
            }
        }
    }

    fun deleteVoice(id: String) {
        voices.deleteDownload(id)
        _state.value = _state.value.copy(readyVoices = computeReadyVoices(_state.value.settings))
    }

    /** 试听：不走降级链，选中什么就用什么，失败就是失败 */
    fun previewVoice(text: String, onResult: (Boolean) -> Unit) {
        val s = _state.value.settings
        player.stop()
        viewModelScope.launch {
            val clip = voices.preview(s, text, s.voiceSpeed)
            if (clip == null || clip.isEmpty) {
                onResult(false)
                return@launch
            }
            player.play(viewModelScope, clip.samples, clip.sampleRate, clip.playbackSpeed) {
                onResult(true)
            }
        }
    }

    fun ttsCacheBytes(): Long = voices.cacheBytes()

    fun clearTtsCache() {
        voices.clearCache()
    }

    private fun computeReadyVoices(s: Settings): Set<String> =
        voices.options().filter { voices.isReady(it.id) }.map { it.id }.toSet()

    // ---------------- 话题 ----------------

    /** 分类：日常 / 科技 / 旅行 / 职场 / 学习 / 场景 / 热点 */
    fun loadTopics(category: String, onResult: (List<Topic>) -> Unit) {
        _state.value = _state.value.copy(busyTopic = true)
        viewModelScope.launch {
            val exclude = topic?.id
            val list = when (category) {
                "场景" -> scenes.fetch("", 20, exclude)
                // 热点/自定义都不走这里：热点要先给方向再拉新闻（fetchNews），
                // 自定义要用户自己输入（buildCustomTopic），都由 AddTeacherScreen 单独驱动
                "热点", "自定义" -> emptyList()
                else -> builtin.fetch(category, 12, exclude)
            }
            _state.value = _state.value.copy(busyTopic = false)
            onResult(list)
        }
    }

    /**
     * 热点第一步：用户给方向，联网找**三条新闻**（只有标题+摘要，还没有开场白）。
     *
     * 失败返回空列表而不是抛错——面板上显示"这次没找到"，用户可以换个说法，
     * 或者直接退回内置话题。为了一个锦上添花的功能把人卡在空白页不值得。
     */
    fun fetchNews(query: String, onResult: (List<Topic>) -> Unit) {
        val s = _state.value.settings
        if (!s.usable || !s.webSearchEnabled) {
            onResult(emptyList())
            return
        }
        _state.value = _state.value.copy(busyTopic = true)
        viewModelScope.launch {
            val list = runCatching { web.fetchNews(s, query) }.getOrDefault(emptyList())
            _state.value = _state.value.copy(busyTopic = false)
            if (list.isNotEmpty()) {
                sessionId?.let { sid -> logUsage(sid, "topic", Usage(searchCount = 1)) }
            }
            onResult(list)
        }
    }

    /**
     * 热点第二步：用户选定一条，把这条新闻的正文搜清楚，生成背景要点 + 开场白。
     *
     * 这一步是"老师真的知道自己在聊什么"的关键。失败返回 (null, 原因)，
     * UI 让用户重试——不要拿候选卡片上那两句摘要凑合，那点信息撑不起六轮对话。
     */
    fun digestNews(picked: Topic, onResult: (Topic?, String?) -> Unit) {
        val s = _state.value.settings
        if (!s.usable) {
            onResult(null, "要先去设置里填 API Key")
            return
        }
        if (!s.webSearchEnabled) {
            onResult(null, "联网出题还没打开（设置 → 话题）")
            return
        }
        _state.value = _state.value.copy(busyTopic = true)
        viewModelScope.launch {
            val t = runCatching { web.digest(s, picked) }.getOrNull()
            _state.value = _state.value.copy(busyTopic = false)
            if (t != null) {
                sessionId?.let { sid -> logUsage(sid, "topic", Usage(searchCount = 1)) }
                onResult(t, null)
            } else {
                onResult(null, "这条新闻没抓到正文，换一条或者再试一次")
            }
        }
    }

    /**
     * 自定义出题：先让模型判断"他到底想聊什么"，再围绕那个意图写开场白。
     *
     * 不做安全检查会把血腥/色情的自定义话题直接变成一个会话，所以这里也过一遍 [Guard]。
     */
    fun buildCustomTopic(input: String, onResult: (Topic?, String?) -> Unit) {
        val s = _state.value.settings
        if (!s.usable) {
            onResult(null, "自定义话题要走模型，得先填 API Key")
            return
        }
        if (Guard.check(input) != Guard.Kind.OK) {
            onResult(null, "这个方向不适合练口语，换一个更阳光的话题吧")
            return
        }
        _state.value = _state.value.copy(busyTopic = true)
        viewModelScope.launch {
            val t = runCatching { custom.build(input, s) }.getOrNull()
            _state.value = _state.value.copy(busyTopic = false)
            if (t != null) onResult(t, null) else onResult(null, "这次没生成出来，换个说法再试")
        }
    }

    // ---------------- 首次进入 ----------------

    /**
     * 第一次进 App：播三位预设老师，并给 Mike 建一条新手引导会话。
     *
     * 只在"一位老师都没有"时跑。v0.6 及之前的老用户只有会话没有老师，
     * 迁移后 teacherId 全是 0 —— 这里播完预设再把它们统一指派给 Mike，
     * 那些历史记录才会出现在首页，而不是变成查不到老师的孤儿。
     */
    fun ensureFirstRun() {
        if (firstRunDone) return
        firstRunDone = true
        viewModelScope.launch {
            // v0.8.3：云端音色已下线，老库里绑着 cloud:* 的老师直接改成对应的本地音色。
            // 不改的话，首页/选老师页会一直显示"需要下载"，点下去还下不到东西。
            runCatching {
                repo.allTeachers().forEach { t ->
                    if (t.voiceId.startsWith("cloud:")) {
                        val nid = com.echo.tutor.tts.VoiceManager.normalize(t.voiceId)
                        repo.updateTeacher(
                            t.copy(
                                voiceId = nid,
                                accentZh = com.echo.tutor.tts.VoiceManager.labelOf(nid),
                            )
                        )
                    }
                }
            }
            if (repo.teacherCount() == 0) {
                val mikeId = repo.seedPresets()
                repo.assignOrphanSessions(mikeId)
                repo.migrateLegacyProfile(mikeId)
            }
            // 一条会话都没有 -> 建新手引导那条，首页不至于空着
            if (repo.sessionCount() == 0) {
                val all = repo.allTeachers()
                val mike = all.firstOrNull { it.isTutorial } ?: all.firstOrNull() ?: return@launch
                val t = com.echo.tutor.data.PresetTeachers.tutorialTopic()
                val sid = repo.createSession(mike.id, t)
                // 开场白写死落库，不走模型：第一次进来那一刻很可能还没填 Key，
                // 而"这个按钮怎么用"必须先看到
                repo.addMessage(
                    sid,
                    Msg(id = 1, type = Msg.Type.TUTOR, en = t.openingEn, zh = t.openingZh)
                )
                profileStore.recordTopic(mike.id, t.titleZh)
            }
        }
    }

    // ---------------- 老师 ----------------

    /**
     * 建一位自定义老师。只落库，不切过去——切由调用方决定（选完话题再进对话）。
     *
     * 音色必选：没有音色的老师是个哑巴，而"继承全局音色"会让两个老师听起来一样，
     * 那正是这次改版要消灭的东西。
     */
    fun createTeacher(
        name: String,
        voiceId: String,
        speed: Float,
        strictness: Int,
        avatarKey: String,
        onDone: (Long) -> Unit,
    ) {
        val n = name.trim().ifBlank { "老师" }.take(12)
        viewModelScope.launch {
            val id = repo.insertTeacher(
                com.echo.tutor.data.TeacherEntity(
                    name = n,
                    accentZh = voiceLabel(voiceId),
                    voiceId = voiceId,
                    avatarKey = avatarKey.ifBlank { "custom" },
                    styleZh = com.echo.tutor.data.PresetTeachers.STYLE_CUSTOM,
                    strictness = strictness,
                    speed = speed,
                    isTutorial = false,
                    builtin = false,
                    sortOrder = 100,
                    createdAt = System.currentTimeMillis(),
                )
            )
            // 新老师还没有记忆，但先把画像行建出来，省得后面到处判 null
            profileStore.load(id)
            onDone(id)
        }
    }

    private fun voiceLabel(id: String): String =
        com.echo.tutor.tts.VoiceManager.OPTIONS.firstOrNull { it.id == id }?.label ?: "自定义音色"

    /** 当前这位老师（首页/设置页要用） */
    fun currentTeacherId(): Long = teacher?.id ?: 0L

    // ---------------- 会话切换 ----------------

    /** 给某位老师开一条新话题。首页要立刻看到这一行，所以会话在创建时就落库 */
    fun startWith(teacherId: Long, topicOverride: Topic? = null) {
        viewModelScope.launch {
            val t = repo.teacher(teacherId) ?: return@launch
            val tt = topicOverride
                ?: com.echo.tutor.topic.TopicBank.random("", null)
                ?: com.echo.tutor.topic.TopicBank.all[0]
            beginSession(t, tt)
        }
    }

    /**
     * 开一条新会话。
     *
     * v0.8 起**没有"聊天中途换话题"**这条路了：话题在建对话时就定死，
     * 换话题的唯一入口是首页 ＋ → 选同一位老师 → 选话题（会新建一条会话，旧的留着）。
     * 理由是用户跑题时老师跟着走才对，硬把话题拽回来会打断沉浸感。
     */
    private fun beginSession(t: com.echo.tutor.data.TeacherEntity, tt: Topic) {
        // 上一个会话如果真聊过，结算一次这位老师的画像衰减。
        // 门槛设在 3 轮：否则"进来看看就退出"也会被算成一次没犯错，
        // 连续切 5 次就能把错误计数砍半，画像会被切坏。
        val prevId = sessionId
        val prevTeacherId = teacher?.id ?: 0L
        val prevStart = sessionStart
        val prevRounds = _state.value.round
        if (prevId != null && prevTeacherId > 0 && prevRounds >= 3) {
            viewModelScope.launch { profileStore.endSession(prevTeacherId, prevStart) }
        }

        player.stop()
        speech.cancel()
        replyGen++
        replyJob?.cancel()
        replyJob = null
        turnGen++
        awaitingRepeat = false
        lastUtterance = ""
        history.clear()
        currentSummary = Summary.EMPTY
        compressedUpTo = 0
        pendingOpeningUsage = null
        msgId = 0

        teacher = t
        topic = tt
        sessionStart = System.currentTimeMillis()
        profileHint = ""

        _state.value = _state.value.copy(
            messages = emptyList(),
            pending = null,
            repeatCount = 0,
            hasDemo = File(ModelManager.dir(ctx), "piper/model.onnx").exists(),
            round = 0,
            topicName = tt.category,
            topicCategory = tt.category,
            topicTitle = tt.titleZh.ifBlank { tt.category },
            sessionId = null,
            phase = Phase.TUTOR_SPEAKING,
            error = null,
            liveText = "",
            micHot = false,
            replyText = "",
            replyZh = "",
            replying = false,
            teacherId = t.id,
            teacherName = t.name,
            teacherAccent = t.accentZh,
            teacherAvatarKey = t.avatarKey,
        )

        viewModelScope.launch {
            // 开场白也要挡住麦克风：连续模式下不挡，老师这张嘴会被自己听见，
            // 然后变成"学生"的一句话再回给老师，自我循环
            pauseMic(true)
            val sid = repo.createSession(t.id, tt)
            sessionId = sid
            _state.value = _state.value.copy(sessionId = sid)
            profileStore.recordTopic(t.id, tt.titleZh.ifBlank { tt.category })
            loadProfileHint(t.id)

            val en: String
            val zh: String
            if (tt.openingEn.isNotBlank()) {
                // **卡片上写的是哪句，老师开口就是哪句。**
                // 之前这里对非教程话题一律让模型重写（llm.opening），结果是：用户在新老师页
                // 挑了一条新闻、看到一句开场白，进对话后听到的却是另一句，而且和新闻无关。
                // 开场白是用户选择的一部分，不是可以二次创作的东西。
                en = tt.openingEn
                zh = tt.openingZh
            } else {
                val opening = runCatching { llm.opening(_state.value.settings, tt) }.getOrNull()
                en = opening?.en ?: ""
                zh = opening?.zh ?: ""
                opening?.usage?.let { logUsage(sid, "opening", it) }
            }
            lastTutorEn = en
            push(Msg(id = ++msgId, type = Msg.Type.TUTOR, en = en, zh = zh))
            history.add("Tutor" to en)
            speak(en) {
                _state.value = _state.value.copy(phase = Phase.IDLE)
                endTurnListening()
            }
        }
    }

    /** 从首页载入一条历史会话，并恢复到"能接着练"的状态 */
    fun openSession(id: Long) {
        if (id == sessionId) return
        player.stop()
        speech.cancel()
        replyGen++
        replyJob?.cancel()
        replyJob = null
        turnGen++
        awaitingRepeat = false
        lastUtterance = ""

        val prevId = sessionId
        val prevTeacherId = teacher?.id ?: 0L
        val prevStart = sessionStart
        val prevRounds = _state.value.round
        if (prevId != null && prevId != id && prevTeacherId > 0 && prevRounds >= 3) {
            viewModelScope.launch { profileStore.endSession(prevTeacherId, prevStart) }
        }

        viewModelScope.launch {
            val s = repo.session(id) ?: return@launch
            val t = repo.topicOf(s)
            val msgs = repo.messagesOf(id)
            val who = repo.teacher(s.teacherId)

            topic = t
            teacher = who
            sessionId = id
            sessionStart = System.currentTimeMillis()
            msgId = repo.maxSeq(id)
            currentSummary = Summary.fromJson(s.summaryJson) ?: Summary.EMPTY
            pendingOpeningUsage = null
            profileHint = ""

            history.clear()
            for (m in msgs) {
                when (m.type) {
                    Msg.Type.TUTOR -> if (m.en.isNotBlank()) history.add("Tutor" to m.en)
                    Msg.Type.USER -> if (m.text.isNotBlank()) history.add("Student" to m.text)
                    else -> {}
                }
            }
            compressedUpTo = countTurnsUpTo(msgs, s.summaryUpToSeq)
            lastTutorEn = msgs.lastOrNull { it.type == Msg.Type.TUTOR }?.en ?: ""
            // v0.9.3：续聊时把"学生最后一句"也接回来。否则卡在批改卡的会话
            // 跟读通过后 finishTurn 拿空句去接话，老师接出来的话不对题
            lastUtterance = msgs.lastOrNull { it.type == Msg.Type.USER }?.text ?: ""
            if (s.teacherId > 0) loadProfileHint(s.teacherId)

            // 上次卡在"这句没读对"上 -> 直接回到批改卡，而不是让用户重说一遍
            val lastMeaningful = msgs.lastOrNull { it.type != Msg.Type.BADGE }
            val stuck = lastMeaningful?.type == Msg.Type.CORRECTION

            _state.value = _state.value.copy(
                messages = msgs,
                pending = if (stuck) analysisOf(lastMeaningful!!) else null,
                phase = if (stuck) Phase.REVIEW else Phase.IDLE,
                repeatCount = 0,
                hasDemo = File(ModelManager.dir(ctx), "piper/model.onnx").exists(),
                round = s.roundCount.coerceAtLeast(0),
                topicName = t.category,
                topicCategory = t.category,
                topicTitle = s.titleZh.ifBlank { t.category },
                sessionId = id,
                error = null,
                liveText = "",
                micHot = false,
                replyText = "",
                replyZh = "",
                replying = false,
                teacherId = s.teacherId,
                teacherName = who?.name ?: "",
                teacherAccent = who?.accentZh ?: "",
                teacherAvatarKey = who?.avatarKey ?: "mike",
            )
        }
    }

    /** 删会话。如果删的正是当前这条，界面应该退回首页（由 UI 决定） */
    fun deleteSession(id: Long) {
        viewModelScope.launch {
            repo.deleteSession(id)
            if (id == sessionId) leaveChat()
        }
    }

    /** 离开当前对话：清干净内存状态，随时可以再进另一条 */
    fun leaveChat() {
        player.stop()
        speech.cancel()
        loop.stop()
        replyGen++
        replyJob?.cancel()
        replyJob = null
        turnGen++
        awaitingRepeat = false
        lastUtterance = ""
        val tid = teacher?.id ?: 0L
        val start = sessionStart
        val rounds = _state.value.round
        if (tid > 0 && rounds >= 3) {
            viewModelScope.launch { profileStore.endSession(tid, start) }
        }
        sessionId = null
        topic = null
        teacher = null
        history.clear()
        currentSummary = Summary.EMPTY
        compressedUpTo = 0
        profileHint = ""
        _state.value = _state.value.copy(
            messages = emptyList(),
            pending = null,
            sessionId = null,
            phase = Phase.IDLE,
            listening = false,
            liveText = "",
            micHot = false,
            replyText = "",
            replyZh = "",
            replying = false,
            round = 0,
            teacherId = 0,
            teacherName = "",
            teacherAccent = "",
            teacherAvatarKey = "mike",
        )
    }

    fun clearAllSessions() {
        viewModelScope.launch {
            leaveChat()
            repo.clearAll()
            profileStore.clearAll()
            firstRunDone = false
            ensureFirstRun()
        }
    }

    fun deleteTeacher(teacherId: Long) {
        viewModelScope.launch {
            val t = repo.teacher(teacherId) ?: return@launch
            if (t.builtin) return@launch
            if (teacherId == teacher?.id) leaveChat()
            repo.deleteTeacher(teacherId)
        }
    }

    fun exportSession(id: Long, onReady: (String) -> Unit) {
        viewModelScope.launch {
            val t = repo.session(id)
            val who = t?.let { repo.teacher(it.teacherId) }
            val md = runCatching {
                repo.toMarkdown(id, who?.name ?: "")
            }.getOrDefault("")
            if (md.isNotBlank()) withContext(Dispatchers.Main) { onReady(md) }
        }
    }

    /** 导出"真正发给模型的那段上下文"，排查"AI 怎么突然不记得了"用 */
    fun exportContext(onReady: (String) -> Unit) {
        val t = topic ?: return
        val sb = StringBuilder()
        sb.append("=== L0-a 系统提示 ===\n").append(Prompts.SYSTEM).append("\n\n")
        sb.append("=== L0-b 会话设定 + 学生画像 + L1 摘要 ===\n").append(pinnedPrompt(t)).append("\n\n")
        sb.append("=== L2 最近对话（真正发出去的部分）===\n")
        val recent = history.takeLast(_state.value.settings.recentTurns * 2)
        sb.append(recent.joinToString("\n") { "${it.first}: ${it.second}" })
        sb.append("\n\n=== 全量历史 ===\n")
        sb.append("共 ${history.size} 轮，已压进摘要 $compressedUpTo 轮\n")
        onReady(sb.toString())
    }

    // ---------------- 用量 ----------------

    fun usageStats(currentOnly: Boolean, onResult: (UsageStats) -> Unit) {
        viewModelScope.launch {
            val sid = sessionId
            val logs = if (currentOnly && sid != null) repo.usageOf(sid) else repo.usageAll()
            var prompt = 0
            var completion = 0
            var cached = 0
            var search = 0
            var tts = 0
            var cost = 0.0
            for (l in logs) {
                prompt += l.promptTokens
                completion += l.completionTokens
                cached += l.cachedTokens
                search += l.searchCount
                tts += l.ttsChars
                cost += l.costCny
            }
            onResult(UsageStats(prompt, completion, cached, search, tts, cost, logs.size))
        }
    }

    /** 逐条明细，统计面板下方那张列表用 */
    fun usageLogs(currentOnly: Boolean, limit: Int, onResult: (List<UsageLogEntity>) -> Unit) {
        viewModelScope.launch {
            val sid = sessionId
            val all = if (currentOnly && sid != null) repo.usageOf(sid) else repo.usageAll()
            onResult(all.sortedByDescending { it.ts }.take(limit))
        }
    }

    fun clearUsage() {
        viewModelScope.launch { repo.clearUsage() }
    }

    // ---------------- 学习档案（老师各记一份，这里给综合视角） ----------------

    /**
     * 档案页的数据。
     *
     * 注意这是**跨老师汇总**：记忆本身仍然各存各的（老师换人就是换人），
     * 但"我这段时间练得怎么样"必须合起来看，否则用户永远只能看到某个老师的片面印象。
     * 汇总里保留每位老师的贡献（[TeacherSlice]），能看出是谁陪出来的。
     */
    fun profileView(onResult: (ProfileView) -> Unit) {
        viewModelScope.launch {
            val teachers = repo.allTeachers()
            val merged = mergePatterns(teachers.flatMap { profileStore.patterns(it.id) })
            val mastered = teachers.flatMap { profileStore.mastered(it.id) }.distinct()
                .take(com.echo.tutor.memory.ProfileStore.MAX_MASTERED)

            val days = repo.dayCounts()
            val logs = repo.practiceLog()
            val roundsByTeacher = repo.roundsByTeacher().associateBy { it.teacherId }
            val (cur, best) = streaks(days.map { it.day })

            onResult(
                ProfileView(
                    patterns = merged,
                    mastered = mastered,
                    totalRounds = days.sumOf { it.n },
                    totalSessions = repo.sessionCount(),
                    activeDays = days.size,
                    streak = cur,
                    bestStreak = best,
                    teachers = teachers.map { t ->
                        val r = roundsByTeacher[t.id]
                        TeacherSlice(
                            teacherId = t.id,
                            name = t.name,
                            avatarKey = t.avatarKey,
                            rounds = r?.rounds ?: 0,
                            patterns = profileStore.patterns(t.id).count { it.count > 0 },
                        )
                    }.filter { it.rounds > 0 || it.patterns > 0 },
                    dayCounts = days,
                    logs = logs,
                )
            )
        }
    }

    /** 同一个 from->to 在两位老师那里都出现过，合并成一条，次数相加 */
    private fun mergePatterns(
        all: List<com.echo.tutor.memory.ErrorPattern>,
    ): List<com.echo.tutor.memory.ErrorPattern> {
        val map = LinkedHashMap<String, com.echo.tutor.memory.ErrorPattern>()
        for (p in all) {
            val old = map[p.key]
            map[p.key] = if (old == null) {
                p
            } else {
                old.copy(
                    label = old.label.ifBlank { p.label },
                    count = old.count + p.count,
                    lastSeen = maxOf(old.lastSeen, p.lastSeen),
                    samples = (old.samples + p.samples).distinct().take(2),
                )
            }
        }
        return map.values
            .filter { it.count > 0 }
            .sortedWith(
                compareByDescending<com.echo.tutor.memory.ErrorPattern> { it.count }
                    .thenByDescending { it.lastSeen }
            )
            .take(24)
    }

    /**
     * 当前连续天数 + 历史最长连续天数。
     *
     * 今天还没练不算断：昨天练过，连续天数就还在——否则用户早上打开 App
     * 看到"连续 0 天"，会有种被清零的挫败感。
     */
    private fun streaks(days: List<String>): Pair<Int, Int> {
        if (days.isEmpty()) return 0 to 0
        val set = days.toHashSet()
        val today = java.time.LocalDate.now()

        var cur = 0
        var d = if (set.contains(today.toString())) today else today.minusDays(1)
        while (set.contains(d.toString())) {
            cur++
            d = d.minusDays(1)
        }

        var best = 0
        var run = 0
        var prev: java.time.LocalDate? = null
        for (raw in days.sorted()) {
            val day = runCatching { java.time.LocalDate.parse(raw) }.getOrNull() ?: continue
            run = if (prev != null && prev.plusDays(1) == day) run + 1 else 1
            if (run > best) best = run
            prev = day
        }
        return cur to best
    }

    /** 「整理标签」：把所有老师的都过一遍。返回是否至少整理出了一组 */
    fun mergeProfileLabels(onResult: (Boolean) -> Unit) {
        val s = _state.value.settings
        viewModelScope.launch {
            var any = false
            for (t in repo.allTeachers()) {
                if (profileStore.mergeLabels(t.id, s)) any = true
                loadProfileHint(t.id)
            }
            onResult(any)
        }
    }

    /** 清空档案 = 让所有老师都重新认识你 */
    fun clearProfile(onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            profileStore.clearAll()
            profileHint = ""
            onDone?.invoke()
        }
    }

    /**
     * 重新算这位老师的画像提示。
     *
     * 缓存成字符串是因为它每轮都要拼进 system——现读库会让每轮多一次 IO，
     * 而且这段在一个压缩周期内必须**逐字不变**才能吃到前缀缓存。
     */
    private fun loadProfileHint(teacherId: Long) {
        if (teacherId <= 0) {
            profileHint = ""
            return
        }
        if (!_state.value.settings.profileEnabled) {
            profileHint = ""
            return
        }
        viewModelScope.launch {
            profileHint = runCatching { profileStore.hint(teacherId) }.getOrDefault("")
        }
    }

    private fun refreshProfileHint() {
        loadProfileHint(teacher?.id ?: 0L)
    }

    // ---------------- 落库 ----------------

    private suspend fun ensureSession(): Long? {
        sessionId?.let { return it }
        val t = topic ?: return null
        val who = teacher ?: return null
        // 兜底路径：正常流程里 beginSession 已经把会话建好了，
        // 走到这儿说明是"没有开场白直接开聊"的极端情况
        val id = repo.createSession(who.id, t)
        sessionId = id
        sessionStart = System.currentTimeMillis()
        val existing = _state.value.messages
        if (existing.isNotEmpty()) repo.addMessages(id, existing)
        pendingOpeningUsage?.let { u ->
            logUsage(id, "opening", u)
            pendingOpeningUsage = null
        }
        _state.value = _state.value.copy(sessionId = id)
        return id
    }

    private fun push(m: Msg) {
        _state.value = _state.value.copy(messages = _state.value.messages + m)
        val sid = sessionId ?: return
        viewModelScope.launch { repo.addMessage(sid, m) }
    }

    private fun pushBadge(text: String, ok: Boolean) {
        push(Msg(id = ++msgId, type = Msg.Type.BADGE, text = text, badgeOk = ok))
    }

    private fun logUsage(sid: Long, kind: String, u: Usage) {
        if (u.total == 0 && u.searchCount == 0) return
        viewModelScope.launch {
            repo.logUsage(
                UsageLogEntity(
                    sessionId = sid,
                    ts = System.currentTimeMillis(),
                    kind = kind,
                    model = _state.value.settings.model,
                    promptTokens = u.prompt,
                    completionTokens = u.completion,
                    cachedTokens = u.cached,
                    searchCount = u.searchCount,
                    costCny = Pricing.cost(u),
                )
            )
        }
    }

    // 语音合成不再产生费用：v0.8.3 起只有本地音色，所以原先那条 "tts" 账单也一并删了

    // ---------------- 收音与提交 ----------------

    /**
     * 「说完了」：把这一整段交给识别。
     *
     * v0.8.1 起"一句话什么时候结束"由用户点按钮决定，不再靠静音猜。
     * 老师正在说、正在识别的时候不接受提交，避免一句话被交两次。
     */
    fun submitSpoken() {
        val s = _state.value
        if (s.boot != Boot.READY) return
        if (!s.listening) return
        when (s.phase) {
            Phase.WORKING, Phase.TUTOR_SPEAKING, Phase.DEMOING, Phase.RECORDING -> return
            else -> loop.requestSubmit()
        }
    }

    // ---------------- 一轮一说：点按钮才开始收音，轮末关掉 ----------------

    fun toggleListen() {
        if (_state.value.listening) stopListening() else startListening()
    }

    fun startListening() {
        val s = _state.value
        if (s.boot != Boot.READY) return
        if (s.listening) return
        player.stop()
        speech.cancel()
        loop.setPaused(false)
        loop.start(viewModelScope)
        _state.value = s.copy(
            listening = true,
            liveText = "",
            micHot = false,
            phase = Phase.IDLE,
            error = null,
        )
    }

    fun stopListening() {
        loop.stop()
        awaitingRepeat = false
        speech.cancel()
        _state.value = _state.value.copy(
            listening = false,
            liveText = "",
            micHot = false,
            phase = Phase.IDLE,
        )
    }

    /** 老师出声时把麦克风挂起，否则会把自己的声音当成学生说的 */
    private fun pauseMic(p: Boolean) {
        loop.setPaused(p)
    }

    /**
     * 说话过程中的增量识别。
     *
     * 每 1.2 秒把"到目前为止这一整段"重识别一次（而不是把碎片拼起来）：
     * 拼接会漏词、重复词，读起来像结巴；整段重识别虽然多花点 CPU，
     * 但每次都是干净的结果，越说越完整，观感就是"字一点点长出来"。
     */
    private fun previewPartial(samples: FloatArray) {
        val engine = asr ?: return
        if (previewJob?.isActive == true) return
        if (_state.value.phase == Phase.WORKING) return
        val gen = turnGen
        previewJob = viewModelScope.launch {
            val t = withContext(Dispatchers.Default) {
                runCatching { engine.transcribe(samples) }.getOrElse { "" }
            }
            // 回撤之后旧段落的预览不能闪回字幕
            if (gen != turnGen) return@launch
            // 这句已经定稿了（被正式识别的结果接管），预览结果回来晚了一步就别写了，
            // 否则定稿字已经被清空，字幕又闪回来一行旧的
            if (_state.value.phase == Phase.WORKING) return@launch
            if (t.isNotBlank()) {
                _state.value = _state.value.copy(liveText = t)
            }
        }
    }

    /** 用户点了「说完了」（或到了 60 秒硬上限）。这句话归谁，只看麦克风当前的主人 */
    private fun onUtterance(samples: FloatArray) {
        _state.value = _state.value.copy(liveText = "", micHot = false)
        when {
            awaitingRepeat -> judgeRepeat(samples)
            else -> analyzeTurn(samples)
        }
    }

    // ---------------- 一轮分析 ----------------

    /**
     * 命中内容安全红线后的那一步：不批改、不计数、不弹批改卡，
     * 老师用一句温和的英文把话头带到明亮的地方，然后继续正常对话。
     *
     * 注意它**不是**告警：不弹窗、不写"违规"、不说教。说这话的人可能正难受。
     * 这句英文照样进 history，所以下一轮老师知道刚才发生了什么，不会突兀地跳回来。
     */
    private fun pushSafetyRedirect(kind: Guard.Kind) {
        val (en, zh) = Guard.redirect(kind)
        if (en.isBlank()) return
        push(Msg(id = ++msgId, type = Msg.Type.TUTOR, en = en, zh = zh))
        history.add("Tutor" to en)
        lastTutorEn = en
        _state.value = _state.value.copy(phase = Phase.TUTOR_SPEAKING)
        pauseMic(true)
        speak(en) {
            _state.value = _state.value.copy(phase = Phase.IDLE)
            endTurnListening()
        }
    }

    private fun analyzeTurn(samples: FloatArray) {
        val engine = asr ?: return
        if (_state.value.phase == Phase.WORKING) return
        // 这一轮的"号"。识别期间用户点了桌宠，号会变，回来就别再往主对话里塞
        val gen = turnGen
        _state.value = _state.value.copy(phase = Phase.WORKING, error = null)
        // 从这句开始到老师说完，麦克风一律不管用。
        // 否则识别+思考那 1~2 秒里用户随口的一句会被当成新的一轮，
        // 而那时候 phase 还是 WORKING，采到的音直接被丢掉——白说。
        pauseMic(true)
        viewModelScope.launch {
            val text = withContext(Dispatchers.Default) {
                runCatching { engine.transcribe(samples) }.getOrElse { "" }
            }
            if (gen != turnGen) return@launch
            if (text.isBlank()) {
                _state.value = _state.value.copy(phase = Phase.IDLE, liveText = "")
                endTurnListening()
                pushBadge("没听清，点按钮再说一次", false)
                return@launch
            }

            // 强规则：只认中文和英语。
            // 出现假名/韩文这类第三种文字 -> 基本是识别错了，当成没听清，不进批改。
            val script = com.echo.tutor.asr.SpeechScript.kind(text)
            if (script == com.echo.tutor.asr.SpeechScript.Kind.NOT_CN_EN) {
                _state.value = _state.value.copy(phase = Phase.IDLE, liveText = "")
                pushBadge("只听中文和英语，再说一次", false)
                endTurnListening()
                return@launch
            }
            // 句子里夹了汉字：不是失败，也不是"听错了"。
            // 那是他某个词想不起来用中文顶上了，交给老师给出完整英文，然后强制跟读。
            val mixed = script == com.echo.tutor.asr.SpeechScript.Kind.HAS_CHINESE

            _state.value = _state.value.copy(liveText = "")
            val sid = ensureSession()
            if (gen != turnGen) return@launch
            push(Msg(id = ++msgId, type = Msg.Type.USER, text = text))

            // 内容安全（死规矩）：命中红线就不走批改。
            // 顺序上必须放在 analyze 之前——不是为了省钱，是"这句话不该被改语法"
            // 这件事必须由代码保证，不能交给模型自觉。
            val guard = Guard.check(text)
            if (guard != Guard.Kind.OK) {
                pushSafetyRedirect(guard)
                return@launch
            }

            val t = topic ?: return@launch
            val result = runCatching {
                llm.analyze(
                    s = effectiveSettings(),
                    pinned = pinnedPrompt(t),
                    history = history.takeLast(_state.value.settings.recentTurns * 2),
                    utterance = text,
                    mixed = mixed,
                )
            }

            result.onFailure { e ->
                if (gen != turnGen) return@onFailure
                _state.value = _state.value.copy(phase = Phase.IDLE, error = e.message)
                // 没填 Key 时不是"网络错误"，别把用户带偏——他正在做识别测试
                if (!_state.value.settings.usable) {
                    pushBadge("没填 Key：上面这句就是识别结果", false)
                } else {
                    pushBadge("网络或接口出错了，再试一次", false)
                }
                endTurnListening()
            }

            result.onSuccess { r ->
                if (gen != turnGen) return@onSuccess
                sid?.let { logUsage(it, "analyze", r.usage) }
                // 错误记到**这位老师**名下，别污染别的老师
                val tid = teacher?.id ?: 0L
                if (tid > 0 && _state.value.settings.profileEnabled) {
                    runCatching { profileStore.recordDiffs(tid, r.analysis.diffs, text) }
                }
                handleAnalysis(r.analysis, text, mixed)
            }
        }
    }

    /**
     * v0.9.2：一次「开始说英语」只管一句话。
     * 这一轮收尾（老师说完 / 出错 / 没听清）就把收音整条关掉，
     * 下一句等用户再点按钮。不再是"点一次一直听"——
     * 麦克风常开会让用户不想说的时候也被收音，还费电。
     * 跟读闸门（REVIEW/REPEATING）属于同一轮内部，不走这里。
     */
    private fun endTurnListening() {
        loop.stop()
        _state.value = _state.value.copy(
            listening = false,
            liveText = "",
            micHot = false,
        )
    }

    private fun handleAnalysis(a0: Analysis, utterance: String, mixed: Boolean = false) {
        // 夹中文的句子一律抬到 must_fix：用户要的是"这句话该怎么说，然后读一遍"。
        // 这件事不能交给模型自觉——它很有可能判 ok，让人带着中文蒙过去。
        val a = if (mixed && a0.verdict != Verdict.MUST_FIX) {
            a0.copy(verdict = Verdict.MUST_FIX)
        } else {
            a0
        }
        _state.value = _state.value.copy(pending = a, error = null)
        lastUtterance = utterance

        // 听写回显：让用户确认有没有被听错。
        // 但如果他自己的气泡里已经一字不差地显示了同一句（而且判定不是"听错了"），
        // 这张卡就是把同一句话又念一遍——整句中文时尤其啰嗦，直接跳过。
        val sameAsBubble = a.verdict != Verdict.UNCLEAR && a.heard.trim() == utterance.trim()
        if (!sameAsBubble) {
            push(
                Msg(
                    id = ++msgId,
                    type = Msg.Type.HEARD,
                    text = a.heard,
                    heardUncertain = a.verdict == Verdict.UNCLEAR,
                )
            )
        }

        when (a.verdict) {
            Verdict.UNCLEAR -> {
                _state.value = _state.value.copy(phase = Phase.IDLE)
                pushBadge("我好像听错了，再说一遍？", false)
                endTurnListening()
            }

            Verdict.OK -> {
                pushBadge("✓ 这句没问题", true)
                history.add("Student" to utterance)
                startReply(utterance)
            }

            else -> {
                push(
                    Msg(
                        id = ++msgId,
                        type = Msg.Type.CORRECTION,
                        original = a.heard,
                        corrected = a.corrected,
                        correctedZh = a.correctedZh,
                        diffs = a.diffs,
                        reason = a.reasonZh,
                    )
                )
                history.add("Student" to utterance)

                // 连续对话模式下的两档处理，这是这套流程最关键的一个取舍：
                // - 小毛病（能听懂，只是不地道）：不卡跟读，但老师也要先把改对的句子读一遍，
                //   读完再接着聊（v0.9.7）。只推卡片不出声，用户永远听不到正确发音。
                // - 会误解的错：必须停下来读对 + 跟读，否则这个错会被一直说下去。
                val gate = !_state.value.listening || a.verdict == Verdict.MUST_FIX
                if (gate) {
                    awaitingRepeat = true
                    _state.value = _state.value.copy(
                        phase = Phase.REVIEW,
                        repeatCount = 0,
                        hasDemo = true,
                    )
                    // v0.9.6：进闸门先关麦，「听示范 / 说一遍」点了才开
                    endTurnListening()
                    // v0.9.7：不论夹不夹中文，批改后老师都先自动读一遍正确句子；
                    // 读完落 REPEATING 等用户点「再说一遍」跟读，跟读过了再接话。
                    playDemo(thenRepeat = true)
                } else {
                    // v0.9.7：先读批改后的句子，读完老师再继续接话
                    playDemo(thenRepeat = false)
                }
            }
        }
    }

    // ---------------- 复述与判定 ----------------

    fun startRepeat() {
        awaitingRepeat = true
        // 「说一遍」点下去就把麦克风打开，别再让用户点一次「开始对话」
        if (!_state.value.listening) startListening()
        _state.value = _state.value.copy(phase = Phase.REPEATING)
    }

    private fun judgeRepeat(samples: FloatArray) {
        val engine = asr ?: return
        val gen = turnGen
        val target = _state.value.pending?.corrected ?: return

        // 判定期间把按钮按灰：手动提交之后连点两下会把同一段判两次
        _state.value = _state.value.copy(phase = Phase.WORKING)
        pauseMic(true)

        viewModelScope.launch {
            val said = withContext(Dispatchers.Default) {
                runCatching { engine.transcribe(samples) }.getOrElse { "" }
            }
            // 判定期间用户点了回撤：这次结果作废，别把旧跟读塞回新对话
            if (gen != turnGen) return@launch
            push(Msg(id = ++msgId, type = Msg.Type.USER, text = said))

            val outcome = Judge.compare(said, target)

            val tries = _state.value.repeatCount + 1
            when {
                outcome.result == Judge.Result.PASS -> {
                    awaitingRepeat = false
                    _state.value = _state.value.copy(phase = Phase.REPEATING, repeatCount = tries)
                    pushBadge("✓ 说对了", true)
                    finishTurn()
                }

                tries >= 2 -> {
                    // 强制放行：卡住不放行是这类产品最致命的设计错误
                    awaitingRepeat = false
                    pushBadge("先跳过，下次再练这句", false)
                    finishTurn()
                }

                else -> {
                    _state.value = _state.value.copy(phase = Phase.REPEATING, repeatCount = tries)
                    // 还要再读一遍，麦克风交回去
                    pauseMic(false)
                    val miss = outcome.missing.take(2).joinToString(" ")
                    pushBadge(
                        if (miss.isBlank()) "差一点，再来一次" else "差「$miss」这几个词，再来一次",
                        false
                    )
                }
            }
        }
    }

    fun skipRepeat() {
        awaitingRepeat = false
        finishTurn()
    }

    /**
     * v0.9.4 回撤：滚回"用户最后一句"之前，让他重新说。
     *
     * 场景：识别错了、或自己本来就说错了，但老师已经批改甚至接话往下聊了。
     * 删掉用户那句及之后的全部消息（气泡/批改/徽章/老师回复），
     * 历史、轮次、列表预览一起回退，然后直接开麦等他说新一句。
     * 在途的识别/批改/接话全部换号作废，否则半截结果会在回撤后爬回来。
     */
    fun undoLastUserTurn() {
        val msgs = _state.value.messages
        val idx = msgs.indexOfLast { it.type == Msg.Type.USER }
        if (idx < 0) return
        val cut = msgs[idx]

        turnGen++
        replyGen++
        replyJob?.cancel()
        replyJob = null
        speech.onDrained = null
        speech.cancel()
        player.stop()
        awaitingRepeat = false

        val keep = msgs.subList(0, idx).toList()
        history.clear()
        for (m in keep) {
            when (m.type) {
                Msg.Type.TUTOR -> if (m.en.isNotBlank()) history.add("Tutor" to m.en)
                Msg.Type.USER -> if (m.text.isNotBlank()) history.add("Student" to m.text)
                else -> {}
            }
        }
        lastUtterance = keep.lastOrNull { it.type == Msg.Type.USER }?.text ?: ""
        lastTutorEn = keep.lastOrNull { it.type == Msg.Type.TUTOR }?.en ?: ""
        msgId = keep.lastOrNull()?.id ?: 0L
        val round = keep.count { it.type == Msg.Type.TUTOR }

        _state.value = _state.value.copy(
            messages = keep,
            pending = null,
            repeatCount = 0,
            replyText = "",
            replyZh = "",
            replying = false,
            liveText = "",
            micHot = false,
            error = null,
            phase = Phase.IDLE,
            round = round,
        )
        val sid = sessionId
        if (sid != null) {
            viewModelScope.launch {
                repo.deleteMessagesFrom(sid, cut.id)
                repo.setRound(sid, round)
            }
        }
        // 回撤本身就是明确的"这句我要重说"，直接开麦，不再多一次按钮
        startListening()
    }

    /** 复述结束后的统一出口：有分析结果就接话，没有就回到待说话 */
    private fun finishTurn() {
        if (_state.value.pending != null || lastUtterance.isNotBlank()) {
            startReply(lastUtterance)
        } else {
            _state.value = _state.value.copy(phase = Phase.IDLE)
            endTurnListening()
        }
        maybeSummarize()
    }

    // ---------------- 老师接话：流式文字 + 按句跟播 ----------------

    /**
     * 流式接话。
     *
     * 为什么不在 analyze 里一起返回：批改必须一次拿全（结构化 JSON 没法流式解析），
     * 而接话是纯文本、可以流。拆开之后，用户看到批改卡的同时老师已经开始说话了。
     *
     * 文字实时流式显示（读得比听得快是正常的），语音按句跟在后面：
     * 一句生成的标点一落，就送一句去合成，所以第一句的声音几乎和文字同时出现。
     */
    private fun startReply(utterance: String) {
        val t = topic ?: return
        val s = effectiveSettings()
        if (!s.usable) {
            _state.value = _state.value.copy(phase = Phase.IDLE)
            return
        }

        replyBuf.setLength(0)
        spokenUpTo = 0

        // 换号 + 取消上一轮：进桌宠时只认最后一个号，旧的流式回调自己退出
        replyGen++
        val myGen = replyGen
        replyJob?.cancel()

        _state.value = _state.value.copy(
            phase = Phase.TUTOR_SPEAKING,
            pending = null,
            repeatCount = 0,
            replyText = "",
            replyZh = "",
            replying = true,
        )
        pauseMic(true)

        val sid = sessionId
        speech.begin()
        speech.onDrained = drained@{
            if (myGen != replyGen) return@drained
            // 老师说完 = 这一轮结束：收音关掉的，下一句等用户点按钮
            endTurnListening()
            _state.value = _state.value.copy(phase = Phase.IDLE, replying = false)
        }

        replyJob = viewModelScope.launch {
            // 历史末尾就是"学生刚说"的那句，别送两遍：模型会以为他重复了一遍自己
            val hist = if (history.lastOrNull() == ("Student" to utterance)) {
                history.dropLast(1)
            } else {
                history
            }
            val r = runCatching {
                llm.replyStream(
                    s = s,
                    pinned = pinnedPrompt(t),
                    history = hist.takeLast(s.recentTurns * 2),
                    utterance = utterance,
                ) { delta -> if (myGen == replyGen) appendDelta(delta) }
            }

            r.onFailure { e ->
                if (myGen != replyGen) return@onFailure
                speech.finish()
                _state.value = _state.value.copy(
                    replyText = "",
                    replyZh = "",
                    replying = false,
                    phase = Phase.IDLE,
                    error = e.message,
                )
                // v0.9.3：接话失败不能静默——留一条徽章，否则用户只看到"老师没说话"
                pushBadge("老师这句没接上（网络或接口出错），点按钮再说一次", false)
                if (_state.value.listening) endTurnListening()
            }

            r.onSuccess { res ->
                if (myGen != replyGen) return@onSuccess
                sid?.let { logUsage(it, "reply", res.usage) }
                val full = res.content.trim()
                val sep = full.indexOf("|||")
                val en = (if (sep >= 0) full.substring(0, sep) else full).trim()
                val zh = if (sep >= 0) full.substring(sep + 3).trim() else ""

                // 末尾没标点的那半句也要读出来。
                // 这里必须用**流式累积的那个原文**来切，不能用上面 trim 过的 en：
                // spokenUpTo 是在原文上下标记的，两边差一个空格就会漏字或读重。
                if (en.length > spokenUpTo) {
                    val rawBuf = replyBuf.toString()
                    val rawSep = rawBuf.indexOf("|||")
                    val rawEn = if (rawSep >= 0) rawBuf.substring(0, rawSep) else rawBuf
                    if (rawEn.length > spokenUpTo) {
                        val rest = rawEn.substring(spokenUpTo).trim()
                        if (rest.count { it.isLetter() } >= 2) speech.enqueue(rest)
                    } else if (en.length > spokenUpTo) {
                        // 兜底：两边长度对不上时，宁可把这句按显示文本补一遍，也别静音结尾
                        val rest = en.substring(spokenUpTo).trim()
                        if (rest.count { it.isLetter() } >= 2) speech.enqueue(rest)
                    }
                }
                speech.finish()

                if (en.isBlank()) {
                    _state.value = _state.value.copy(replyText = "", replying = false)
                    pushBadge("老师没接上这句，再说一次试试", false)
                    return@onSuccess
                }

                val round = _state.value.round + 1
                lastTutorEn = en
                push(Msg(id = ++msgId, type = Msg.Type.TUTOR, en = en, zh = zh))
                history.add("Tutor" to en)
                sessionId?.let { id -> viewModelScope.launch { repo.setRound(id, round) } }
                _state.value = _state.value.copy(
                    round = round,
                    replyText = "",
                    replyZh = "",
                    replying = false,
                )

                maybeSummarize()

                // 每 10 轮归并一次这位老师的画像标签（一次小调用，约 0.001 元）
                val tid = teacher?.id ?: 0L
                if (round > 0 && round % 10 == 0 && tid > 0 && _state.value.settings.profileEnabled) {
                    viewModelScope.launch {
                        runCatching { profileStore.mergeLabels(tid, _state.value.settings) }
                        loadProfileHint(tid)
                    }
                }
            }
        }
    }

    /** 流式增量：拆出英文/中文，更新气泡，顺手把成句的部分送去合成 */
    private fun appendDelta(d: String) {
        replyBuf.append(d)
        val full = replyBuf.toString()
        val sep = full.indexOf("|||")
        // 分隔符可能被拆在两个 chunk 里（先来 "||" 再来 "|"），
        // 没拼完之前显示层要把它去掉，否则气泡里会闪出几个竖线
        val en = (if (sep >= 0) full.substring(0, sep) else full).trimEnd('|')
        val zh = if (sep >= 0) full.substring(sep + 3) else ""
        _state.value = _state.value.copy(
            replyText = en.trim(),
            replyZh = zh.trim(),
            replying = true,
        )
        pumpSentences(en)
    }

    /** 把已经完整的句子送进 TTS 队列。按句末标点切，避开 3.5 这种小数点 */
    private fun pumpSentences(en: String) {
        var i = spokenUpTo
        while (i < en.length) {
            val c = en[i]
            if (c == '.' || c == '!' || c == '?') {
                val nextOk = i + 1 >= en.length || !en[i + 1].isDigit()
                if (nextOk) {
                    val sentence = en.substring(spokenUpTo, i + 1).trim()
                    if (sentence.count { it.isLetter() } >= 2) speech.enqueue(sentence)
                    spokenUpTo = i + 1
                }
            }
            i++
        }
    }

    // ---------------- L1 摘要压缩 ----------------

    /**
     * 触发条件按 token 而不是轮数（研究里明确：threshold on tokens, not turn count）。
     * 异步执行，用户永远不等；失败就保留旧摘要，下一轮再试。
     */
    private fun maybeSummarize() {
        val sid = sessionId ?: return
        val s = _state.value.settings
        if (!s.usable) return
        if (_state.value.summarizing) return

        val keep = (s.recentTurns * 2).coerceAtLeast(2)
        val total = history.size
        if (total - compressedUpTo <= keep + 2) return

        val start = compressedUpTo
        val end = total - keep
        if (end <= start) return

        val pending = history.subList(start, end).toList()
        val est = TokenEstimator.estimateTurns(pending) +
            TokenEstimator.estimate(currentSummary.toPrompt())
        if (est < s.summaryThreshold) return

        _state.value = _state.value.copy(summarizing = true)
        viewModelScope.launch {
            val old = currentSummary
            val result = runCatching { summarizer.compress(s, old, pending) }.getOrNull()
            if (result != null) {
                currentSummary = result.summary
                compressedUpTo = end
                repo.saveSummary(sid, result.summary.toJson(), seqForTurn(end))
                logUsage(sid, "summarize", result.usage)
            }
            _state.value = _state.value.copy(summarizing = false)
        }
    }

    /** history 第 idx 个轮次对应哪条消息的 seq，用于记录摘要覆盖到哪 */
    private fun seqForTurn(idx: Int): Long {
        if (idx <= 0) return 0
        val turns = _state.value.messages.filter {
            it.type == Msg.Type.TUTOR || it.type == Msg.Type.USER
        }
        return turns.getOrNull(idx - 1)?.id ?: 0L
    }

    private fun countTurnsUpTo(msgs: List<Msg>, upToSeq: Long): Int {
        if (upToSeq <= 0) return 0
        return msgs.count {
            (it.type == Msg.Type.TUTOR || it.type == Msg.Type.USER) && it.id <= upToSeq
        }
    }

    /**
     * L0-b：老师身份 + 会话设定（稳定）+ 这位老师记住的画像 + 摘要（压缩周期内稳定）
     *
     * 新手引导那段按**轮次**注入，一轮只带一个功能。让模型自己安排的话，
     * 它会把五个功能一口气罗列成说明书——那正是我们要避免的东西。
     */
    private fun pinnedPrompt(t: Topic): String = Prompts.pinned(
        topicEn = t.openingEn,
        category = t.category,
        summaryPrompt = currentSummary.toPrompt(),
        profileHint = if (_state.value.settings.profileEnabled) profileHint else "",
        taskZh = t.sceneTaskZh,
        teacherName = teacher?.name ?: "",
        teacherStyle = teacher?.styleZh ?: "",
        guideHint = if (t.category == com.echo.tutor.data.PresetTeachers.TUTORIAL_CATEGORY) {
            Prompts.tutorialGuide(_state.value.round)
        } else {
            ""
        },
        topicContext = t.contextZh,
        isNews = t.category == "热点",
    )

    /** 从落库的批改消息重建 Analysis，供续聊时恢复批改卡 */
    private fun analysisOf(m: Msg): Analysis = Analysis(
        verdict = Verdict.MINOR,
        heard = m.original,
        corrected = m.corrected,
        correctedZh = m.correctedZh,
        diffs = m.diffs,
        reasonZh = m.reason,
        replyEn = "",
        replyZh = "",
    )

    // ---------------- 语音 ----------------

    /**
     * 读批改后的正确句子。
     * [thenRepeat] = true：读完落跟读闸门（MUST_FIX / 手动点「听示范」）；
     * false：读完老师直接接着聊（小毛病档，v0.9.7）。
     */
    fun playDemo(thenRepeat: Boolean = true) {
        val a = _state.value.pending ?: return
        demoThenRepeat = thenRepeat
        player.stop()
        // 示范是从喇叭里出来的，麦克风必须闭着，否则会被当成用户说的
        pauseMic(true)
        _state.value = _state.value.copy(phase = Phase.DEMOING)
        viewModelScope.launch {
            val s = effectiveSettings()
            val clip = voices.synth(s, a.corrected, s.voiceSpeed)
            if (clip == null || clip.isEmpty) {
                pushBadge("语音合成失败，检查网络或换个音色", false)
                if (thenRepeat) {
                    _state.value = _state.value.copy(phase = Phase.REVIEW)
                    endTurnListening()
                } else {
                    // 示范合成失败不该把聊天卡死：直接接话
                    startReply(lastUtterance)
                }
                return@launch
            }
            player.play(viewModelScope, clip.samples, clip.sampleRate, clip.playbackSpeed) {
                if (thenRepeat) {
                    awaitingRepeat = true
                    _state.value = _state.value.copy(phase = Phase.REPEATING)
                    // v0.9.6：示范读完 = 老师说完，关麦等用户点「再说一遍」，
                    // 不再自动把麦克风交还（那会让底部停在"说完了"，用户不想说也被收音）
                    endTurnListening()
                } else {
                    // v0.9.7：正确句子读完了，老师接着回答 / 继续聊
                    awaitingRepeat = false
                    startReply(lastUtterance)
                }
            }
        }
    }

    fun replayTutor() {
        replay(lastTutorEn)
    }

    /** 重播任意一句老师说过的话（点气泡上的「重播」） */
    fun replay(text: String) {
        val t = text.ifBlank { lastTutorEn }
        if (t.isBlank()) return
        player.stop()
        // 重播也是喇叭出声，收音先闭着，播完再还回去
        pauseMic(true)
        speak(t) {
            if (_state.value.listening) pauseMic(false)
            when (_state.value.phase) {
                Phase.TUTOR_SPEAKING -> _state.value = _state.value.copy(phase = Phase.IDLE)
                // 示范播放中点卡片上的「重播这句」：播完按示范原本的去向落，
                // 别把"读完就接话"的小毛病档误落进跟读闸门
                Phase.DEMOING -> {
                    if (demoThenRepeat) {
                        awaitingRepeat = true
                        _state.value = _state.value.copy(phase = Phase.REPEATING)
                        endTurnListening()
                    } else {
                        startReply(lastUtterance)
                    }
                }
                else -> {}
            }
        }
    }

    private fun speak(text: String, onDone: () -> Unit) {
        viewModelScope.launch {
            val s = effectiveSettings()
            val clip = voices.synth(s, text, s.voiceSpeed)
            if (clip == null || clip.isEmpty) {
                withContext(Dispatchers.Main) { onDone() }
                return@launch
            }
            player.play(viewModelScope, clip.samples, clip.sampleRate, clip.playbackSpeed) { onDone() }
        }
    }

    fun stopSpeaking() {
        val wasDemo = _state.value.phase == Phase.DEMOING
        player.stop()
        // 流式回复是"按句排队"的：只 stop player，下一句合成完还会接着响。
        // 必须把整个队列撤掉。文字那边不打断，让模型继续写，用户还能看完整句。
        speech.cancel()
        val p = _state.value.phase
        if (p == Phase.TUTOR_SPEAKING) {
            _state.value = _state.value.copy(phase = Phase.IDLE, replying = false)
            endTurnListening()
        } else if (wasDemo) {
            if (demoThenRepeat) {
                // 打断示范后回到批改卡，别让用户掉进"既不能听也不能说"的死角
                _state.value = _state.value.copy(phase = Phase.REVIEW)
                endTurnListening()
            } else {
                // 小毛病档：示范被打断也不卡聊天，老师接着说
                startReply(lastUtterance)
            }
        }
    }

    fun micLevel(): Float = loop.amplitude

    override fun onCleared() {
        super.onCleared()
        player.stop()
        loop.stop()
        speech.shutdown()
        asr?.release()
        voices.release()
        val tid = teacher?.id ?: 0L
        if (sessionId != null && tid > 0 && _state.value.round >= 3) {
            // 尽力而为：进程要走了，这个协程可能来不及跑完
            viewModelScope.launch { runCatching { profileStore.endSession(tid, sessionStart) } }
        }
    }
}
