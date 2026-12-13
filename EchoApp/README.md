# Echo — 安卓英语口语私教

按住说话 → 老师把你说的原话打出来 → 用「改动最小」的方式给一个更好的版本 → 放一遍标准发音 → **你必须自己再读一遍才算过关** → 过关后继续聊。

语音识别和语音合成全在手机本地跑（sherpa-onnx：SenseVoice 识别 + Piper 合成），只有「中文讲解」这一步走云端大模型。

---

## 当前状态

| 项 | 状态 |
|---|---|
| 代码 | ✅ 44 个 Kotlin 文件 + Compose UI |
| 编译 | ✅ **已通过**（Gradle 8.9 + AGP 8.7.2 + Kotlin 2.0.21，JDK 17） |
| APK | ✅ **v0.9.8 / versionCode 20**，已用 debug 证书签名，`com.echo.tutor`，minSdk 27 / targetSdk 35，已装机 |
| 安装 | ⏸ 卡在 MIUI 的「USB 安装」开关（见文末第 1 条坑） |
| 真机运行 | ⬜ v0.2.0 跑过一轮；v0.5.0 ~ v0.9.0 待测 |
| 唯一联网点 | `LlmClient.kt`，OpenAI 兼容的 `/chat/completions` |

**不需要 Android Studio。** 本机没有装 Studio、也没有全局 Gradle，是靠 `D:\SpeekEnglish` 里自带的一套命令行工具链编出来的。

---

## 怎么编译

### 一条命令

```powershell
cd D:\SpeekEnglish
build.cmd
```

`build.cmd` 会自己设置好 `JAVA_HOME` / `ANDROID_HOME` / `GRADLE_USER_HOME`（全部指向 D 盘，不污染 `C:\Users\...\.gradle`），然后调 `tools\gradle-8.9\bin\gradle.bat`。

其它用法：

```powershell
build.cmd assembleRelease   # release 包
build.cmd clean             # 清理
build.cmd installDebug      # 直接装到连着的手机
```

产物：`D:\SpeekEnglish\EchoApp\app\build\outputs\apk\debug\app-debug.apk`

### 这套工具链是从哪来的（约 250 MB，不是 3 GB）

| 组件 | 大小 | 位置 | 来源 |
|---|---|---|---|
| build-tools 35.0.0 + platform-35 (android.jar) | 124 MB | `sdk/` | `dl.google.com` 直链 |
| Gradle 8.9 | 130 MB | `tools/gradle-8.9/` | 腾讯云镜像（官方 `services.gradle.org` 国内不可达） |
| sherpa-onnx 预编译 `.so` | 30 MB | `app/src/main/jniLibs/arm64-v8a/` | GitHub release v1.13.4 |
| sherpa-onnx Kotlin API（22 个 `.kt`） | 130 KB | `app/src/main/java/com/k2fsa/sherpa/onnx/` | `sherpa-onnx/kotlin-api/` |
| SenseVoice int8 | 228 MB | `app/src/main/assets/models/sensevoice/` | hf-mirror（**只取 int8，不下 1 GB 整包**） |
| Piper en_US-lessac-medium | 63 MB + 18 MB espeak-ng-data | `app/src/main/assets/models/piper/` | hf-mirror |

依赖缓存（AGP、Compose、Kotlin）另外占 `gradle-home/` 1.7 GB，是 Gradle 的固定开销。

一键重建环境：`setup-sdk.cmd`。

> ⚠️ **为什么没有 AAR**：sherpa-onnx 官方**不发布 AAR**，只发布预编译 `.so` 和一份 Kotlin API 源码。网上教程里那个 `implementation("...sherpa-onnx...")` 坐标是不存在的。本项目按官方支持的方式集成（`.so` + 源码），`app/build.gradle.kts` 里那行 AAR 依赖写成了「文件存在才生效」，你自己编出 AAR 也能用。

### 手动编译（不走 build.cmd）

```powershell
$env:JAVA_HOME="D:\develop\JAVA17"
$env:ANDROID_HOME="D:\SpeekEnglish\sdk"
$env:GRADLE_USER_HOME="D:\SpeekEnglish\gradle-home"
cd D:\SpeekEnglish\EchoApp
D:\SpeekEnglish\tools\gradle-8.9\bin\gradle.bat assembleDebug --console=plain
```

---

## 装上手机

**已经替你推到手机上了**：`/sdcard/Download/Echo-debug.apk`

最省事：手机上打开「文件管理 → 下载 → Echo-debug.apk」直接点安装。

如果 `adb install` 报 `INSTALL_FAILED_USER_RESTRICTED`，那是 MIUI 的限制，跟 APK 无关：

> 设置 → 更多设置 → 开发者选项 → 打开「**USB 安装**」
> （这个开关要求手机已登录小米账号并插入 SIM 卡）
>
> 同时还建议打开「USB 调试（安全设置）」，它管的是通过 USB 模拟点击/安装。

打开之后重跑 `build.cmd installDebug` 就能装。

---

## 首次启动会发生什么

1. 进度条「正在准备语音模型 x%」——把 306 MB 从 APK 的 assets 复制到应用私有目录，约 30–60 秒，**只此一次**
2. 填接口：默认 `https://api.deepseek.com/v1` + `deepseek-flash`，粘一个 API Key
3. 落到**首页**（会话列表）。列表里已经有一条：「Mike · 先花两分钟，教你怎么用」
4. 点进去，Mike 先告诉你下面那个大按钮怎么用，之后的每一轮顺带教一个功能

> 💡 **不想现在花钱买 Key？** 填 Key 界面底部有一行小字「**先不填，只测语音识别**」：
> 点一下大按钮说话 → 气泡里出现识别结果 → 分析那一步提示「没填 Key」。
> 这条路径专门用来做「第一周验证」，**零 API 费用**。

> 首次启动会顺手给数据库播三位老师（Mike / Ryan / Stella）。
> 从 v0.6 及更早覆盖上来的老会话，会在这一步统一指派给 Mike —— 数据一条不丢。

---

## 代码结构

```
app/src/main/java/com/echo/tutor/
├── MainActivity.kt          5 个页面手写导航（首页 / 聊天 / 加老师 / 设置 / 档案）
├── core/
│   ├── Config.kt            全局设置：API Key / 默认音色 / 语速 / 严格度
│   ├── Guard.kt             内容安全词表（血腥/色情/自伤/绝望）+ 五种带回话题的话术
│   └── ModelManager.kt      首启解压 assets → filesDir（按字节算进度）
├── data/
│   ├── Entities.kt          teachers / teacher_profile / sessions / messages / usage
│   ├── LearningLog.kt       学习档案的只读投影（DayCount / PracticeRow / TeacherRounds）
│   ├── Daos.kt              Room DAO
│   ├── EchoDb.kt            version 4，含 2→3、3→4 迁移
│   ├── Teachers.kt          三位预设老师 + 写死的新手引导话题
│   └── EchoRepo.kt          唯一持久化入口；首页那一行的预览状态也在这里算
├── memory/
│   └── Profile.kt           按 teacherId 隔离的学生画像（分老师长期记忆）
├── audio/
│   ├── Recorder.kt          AudioRecord，16 kHz，VOICE_RECOGNITION 音源
│   └── Player.kt            AudioTrack 播放 Float32 PCM，可随时打断
├── asr/AsrEngine.kt         SenseVoice 离线识别（中英日韩粤混说）
├── tts/                     Piper 离线合成（v0.8.3 起只有本地女声/男声）+ 按句播放队列
├── llm/
│   ├── Types.kt             Verdict / Analysis / Msg / 话题模型
│   ├── Prompts.kt           教学约束 + 老师人设 + 新手引导（按轮次注入）
│   └── LlmClient.kt         唯一联网点，OpenAI 兼容
├── session/
│   ├── Judge.kt             复述判定（Levenshtein，0.85 / 0.60 两档）
│   └── SessionEngine.kt     全部流程状态机（含老师上下文与音色覆盖）
└── ui/
    ├── Theme.kt             配色（暖白底 + 深蓝 + 暖黄 + 墨绿）
    ├── HomeScreen.kt        首页会话列表（微信排版：名字 17sp / 头像 48dp / 长按出菜单）
    ├── AddTeacherScreen.kt  两步：选老师 → 选第一个话题（内置 / 场景 / 热点 / 自定义）
    ├── TopicPanes.kt        话题三块面板：TopicCard / HotPane（两段式）/ CustomPane
    ├── ChatScreen.kt        气泡、听写回显卡、批改卡、按住说话
    ├── Avatar.kt            按槽位存头像（student / teacher<id>）
    ├── ProfileScreen.kt     学习档案：热力图 + 跨老师汇总 + 按天分组的练习记录
    └── BootScreen.kt        解压进度 / 填 Key / 错误
```

## v0.8.0 的结构：话题在建对话时定死，聊天中途不换

```
新建对话（首页 ＋）
  └─ 选老师 → 选话题
       ├─ 内置/场景   120 条离线卡 —— 选完直接开
       ├─ 热点        写方向 → fetchNews() 出三条新闻（无开场白）
       │                      → 选中一条 → digestNews() 搜正文
       │                      → context_zh + opening_en 一起回来，落进 topicContextZh
       └─ 自定义      输入中文 → 模型先判 intent_zh（"你想聊的是…"）
                              → 再围绕它写开场白，intent 也落进 topicContextZh
聊天页顶栏：← ＋ 头像 ＋ 老师名/话题 ＋ Live2D 小人（**没有换话题**）
```

**为什么删掉「换话题」**：用户跟老师聊着聊着偏题是常态，老师应该跟着走，而不是让用户
去点一个开关把话题换掉。话题在建立这段关系时就定了，之后它只是 system 里的一个锚点。

**为什么热点要两段**：一次调用既挑三条新闻又写三句开场白，模型根本没读过任何一条正文，
开场白只能拿标题瞎猜。表现在产品上就是"新闻话题聊两轮就跑偏"。现在第一段只挑，
第二段专门去搜这条的正文，`context_zh` 落库后每轮注进 system，老师才真的知道自己在聊什么。

三条硬规则，改代码前先记住：

1. **一条会话 = 一位老师 + 一个话题。** 想换话题就新建一条，不覆盖旧的。
2. **记忆按老师隔离。** `teacher_profile` 以 `teacherId` 为主键；老师 A 记的错，老师 B 看不到。
   （**学习档案页是例外**：那一页跨老师汇总给你看，但不改各人记的东西。）
3. **音色跟着老师走。** 用 `effectiveSettings()` 现算，**不写回全局 settings**——写回的话，加一个自定义老师再删掉，用户自己的默认音色就回不去了。

### 内容安全（这是死规矩，别绕过）

用户在对话里说出**血腥 / 色情 / 自伤 / 绝望**的内容时，老师必须停下来把话头带回明亮处。

- 第一层在代码里：`core/Guard.kt` 的词表，命中就**立刻**回一句话，不调模型、不批改、不计入画像
- 第二层在提示词里：`Prompts.SYSTEM` 第 7 条 + `Prompts.REPLY` 的【红线】段，兜住词表漏掉的表述
- 自伤优先级最高，用的是最关切那套话术：表达"谢谢你告诉我"、建议找身边信任的人、**不给任何医疗建议**
- 词表**故意不收** `die / dead / 崩溃 / 受不了` 这类日常夸张，只收明确说法

> 为什么非要在代码里做：这事不能靠模型的自觉，"偶尔顺着聊下去"发生在自伤话题上代价太大。

## 一轮对话怎么走的

```
老师开场（TTS 播英文，中文小字）
   ↓
用户按住说话 ──→ ASR ──→ 用户气泡显示识别文本
   ↓
LLM 分析
   ↓
┌──────────────────────────────────────┐
│ 「我听到的是 ___」  ← 永远第一张卡     │  这是产品核心：
└──────────────────────────────────────┘  让用户当 ASR 的校验器
   ↓
verdict = ok      → 「✓ 这句没问题」→ 老师接话 → 下一轮
verdict = unclear → 「我好像听错了，再说一遍」
verdict = minor   → 批改卡（原句划红、改后标绿、一句中文理由）
must_fix             ↓
                   [听示范] [说一遍] [跳过]
                     ↓
                   TTS 播标准发音 → 自动进「跟着说」
                     ↓
                   二次 ASR → Judge 比对
                     ├ ≥0.85 通过 → 老师接话
                     ├ 0.60~0.85 → 「差「xx」这几个词，再来一次」
                     ├ <0.60   → 重来
                     └ 第 2 次必放行 ← 卡住不放行是这类产品最致命的设计错误
```

---

## 关键设计决策（改之前先读）

| 决定 | 理由 |
|---|---|
| **识别必须 SenseVoice，228 MB 不能省** | 唯一支持中英日韩粤**混说**的模型。用户卡壳蹦一句「我不会」是常态，纯英文模型遇到中文直接输出垃圾。 |
| **TTS 用 Piper 不用 Kokoro** | Kokoro 的 int8 版在部分设备上比 fp32 **慢一倍**（iPhone 15 实测 39s vs 19s）。Piper 更小更稳。 |
| **模型首启解压到 filesDir（方案 A）** | sherpa 的 JNI **只接受文件路径**，不能从 AssetManager 压缩流加载。把 `.onnx` 伪装成 `.so` 塞 jniLibs 能省解压，但 Google Play 会拒非 ELF。 |
| **LLM 走云端** | 本地能跑的中文讲解模型（3B 级）在手机上 8–15 tok/s，一段 80 字讲解要 20 秒。省的钱不值这体验。 |
| **判定只看文本相似度** | 用户是在**模仿标准句**，识别率比自由说话高，文本比对更稳。音素级评分是另一个量级的工程。 |
| **第 2 次复述必放行** | 卡住不放行是这类产品最致命的设计错误。 |
| **话题用 12 条预置，不接实时新闻** | LLM 编新闻的代价太大（用户会当真）。接 RAG 是 v2 的事。 |
| **中文讲解只有文字** | Piper 这个音色只读英文。双语模型要再塞 100 MB，不值。 |

---

## 调优手册

| 想改什么 | 改哪里 |
|---|---|
| 老师语速（跟读建议 0.85–0.9） | `core/Config.kt` 的 `voiceSpeed` |
| 判定宽严 | `session/Judge.kt` 的 `0.85f` / `0.60f` |
| 批改严格度 | 填 Key 界面的「宽松 / 标准」，或 `Prompts.analyzeUser` |
| 话题库 | `llm/Types.kt` 的 `Topics.all` |
| 老师口吻 / 教学规则 | `llm/Prompts.kt` 的 `SYSTEM` |
| 换男声/其他音色 | 换 Piper 模型（[tts-models](https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models)），多说话人模型用 `Config.voiceId` 切换 |
| 换成豆包/自建网关 | 填 Key 界面的「接口地址」+「模型名」，代码不用改 |

---

## 第一周该干的事（只有一件）

**别急着写功能，先验证识别质量。**

1. 装上 APK，用「先不填，只测语音识别」这条路径（不花钱）
2. 录 **20 句你自己说的英文**，覆盖：短句、长句、有口音的词、中英混说
3. 数一下：20 句里有几句的关键词被听错

错误率 < 15% → 方案成立，继续。
> 30% → 先别往下做。去调 `AsrEngine` 的 `language`（`auto` → `en`）、换 fp32 模型（更准但慢），或加 VAD 切句。**这一条不解决，后面所有功能都是白做。**

---

## 已知坑（都是实际踩过的）

1. **MIUI 装不上**：`INSTALL_FAILED_USER_RESTRICTED`。要去开发者选项打开「USB 安装」，这个开关要求登录小米账号 + 插 SIM 卡。改 `verifier_verify_adb_installs` 之类的系统设置**没用**。
2. **Gradle 官方源国内不可达**：`services.gradle.org` 和 `downloads.gradle.org` 都连不上。已把 `gradle-wrapper.properties` 指向腾讯云镜像。
3. **AGP 会偷偷多下一个 build-tools**：AGP 8.7 的默认 buildToolsVersion 是 34.0.0，即使你只有 35。已在 `app/build.gradle.kts` 里显式 `buildToolsVersion = "35.0.0"` 钉住。
4. **sherpa-onnx 的 API 会变**：本项目按 **v1.13.4** 写。所有 API 依赖收敛在 `asr/AsrEngine.kt` 和 `tts/TtsEngine.kt`。已踩过：`tts.sampleRate` / `tts.numSpeakers` 在 Kotlin 里是**函数**（`sampleRate()`），写成属性编译不过。
5. **`const val` 不能用 `trimIndent()`**：不是编译期常量。`Prompts.kt` 里已改成 `val`。
6. **`Modifier.weight(1f)` 只能在 ColumnScope/RowScope 里用**：`MessageList` 必须是 `ColumnScope.MessageList` 扩展函数，否则编译报 `Expression 'weight' of type 'kotlin.Float' cannot be invoked as a function`。
7. **`espeak-ng-data/` 必须存在**，缺了 TTS 初始化直接崩，报错信息还很不明显。
8. **编译时别同时往 `assets/` 拷文件**：`mergeDebugAssets` 会失败。
9. **模拟器跑不了**：只打了 `arm64-v8a`。
10. **改 `assets/models` 里任何文件，必须把 `core/ModelManager.kt` 的 `MODEL_VERSION` 加 1**，否则已装机的用户不会重新解压。
11. **Room 加 NOT NULL 列必须给 DEFAULT**：`ALTER TABLE ... ADD COLUMN x INTEGER NOT NULL DEFAULT 0`，否则已有行的迁移直接失败。Room 只在实体显式写 `@ColumnInfo(defaultValue)` 时才校验默认值，没写不会 schema mismatch。
12. **迁移里不要塞中文长文本**：v3 迁移里建了 `teachers` 表但**没插数据**，改为首启用 Kotlin 插（`EchoRepo.seedPresets`）。SQL 字符串里转义中文和引号太容易错，而且改文案还得再改迁移。
13. **头像按槽位存，id 变了就是另一个人**：`AvatarStore.slotForTeacher(id)` = `"teacher$id"`。用固定的 `"teacher"` 槽位的话，删掉一位老师再加一位，新人会继承旧人的脸。
14. **别把老师音色写回全局 `settings`**：`effectiveSettings()` 每次现算。写回的话，加一个自定义老师再删掉，用户自己的默认音色就永远回不去了。
15. **`combinedClickable` 是实验 API**：`HomeScreen` 里 `clickableNoRipple` 必须挂 `@OptIn(ExperimentalFoundationApi::class)`，否则编译报 "This foundation API is experimental"。
16. **别再往聊天页加「换话题」**：`TopicSheet.kt` 已删，话题面板现在只有 `TopicPanes.kt` 一份，唯一入口是新建对话。同一段话题选择逻辑留两份，迟早会改漏一处（v0.7 的「热点看不到」就是这么来的）。
17. **`topicContextZh` 必须每轮注进 system**：新闻聊两轮就跑偏、老师忘了自己在说哪条新闻，根因都是这个字段没传。入口在 `SessionEngine.pinnedPrompt()` 的 `topicContext` / `isNews`。
18. **`dayCounts()` 里的 `'localtime'` 不能省**：`date(createdAt/1000,'unixepoch')` 是 UTC，晚上 8 点之后说的话会被算到第二天，热力图看着就像"今天没练"。
19. **开场白一律用卡片原句**：`beginSession` 里优先用 `topic.openingEn`。走 `llm.opening()` 重写的话，用户在卡片上挑的那句和老师真说的那句会对不上，等于白挑。
20. **`build.cmd` 保持 CRLF，别塞 `goto` 标签**：cmd.exe 对纯 LF 换行的批处理里 `goto :label` 解析不可靠，会整段当命令执行、报一堆"不是内部或外部命令"。要加逻辑就写在同一条 `for ... do (...)` 里。

---

## 下一步（v0.8.0 还没有的）

- [ ] **删除 / 编辑老师的入口**。`EchoRepo.deleteTeacher`（级联删会话、画像）和 `updateTeacher` 都已就位，只差首页头像菜单里一个「管理老师」页
- [ ] 热力图点某一天 → 看当天的练习详情（现在只有颜色，点不动）
- [ ] 首页搜索（会话超过二三十条才有意义）
- [ ] 记忆压缩的可视化（四层压缩都在跑，但界面看不到"它压了什么"）
- [ ] 发音评分（GOP 强制对齐，做「音素级」而不只是「内容级」）
- [ ] 打断老师的语音（现在只能点「停止播放」）
- [ ] 免费层限流（每天 3 分钟语音）
- [ ] release 包签名（现在是 debug 证书）
