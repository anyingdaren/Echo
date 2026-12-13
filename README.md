# Echo — 能纠音、逼你开口的安卓英语口语私教

> 语音识别和语音合成**全部在手机本地跑**，一个字节都不经云端。只有「这句英文怎么改、为什么」这一步才走大模型。

Kotlin · Jetpack Compose · sherpa-onnx（SenseVoice + Piper）· Room · minSdk 27 · 只出 arm64-v8a

---

## 长什么样

| 首页：按老师分组 | 选老师：六种教法 | 逐句批改：两处问题 |
|:---:|:---:|:---:|
| <img src="docs/images/03-home.png" width="240"> | <img src="docs/images/01-teachers.png" width="240"> | <img src="docs/images/05-correction.png" width="240"> |
| 黄色「待跟读」= 卡在等你读完 | 音色、教法、记忆各自独立 | 红划错、绿给改法，下面接「听示范 / 说一遍」 |

| 跟读过关 | 中文混说也算错 | 介词与搭配 |
|:---:|:---:|:---:|
| <img src="docs/images/04-pass.png" width="240"> | <img src="docs/images/07-chinese-mix.png" width="240"> | <img src="docs/images/06-travel.png" width="240"> |
| 比对第二次识别结果，过了才放你走 | 夹中文不算「说错」，但会被改写成完整英文 | `in the airport` → `at the airport`，`will lost` → `get lost` |

<p align="center">
  <img src="docs/images/02-correction.png" width="320" alt="词汇误用：clear up vs clearer">
</p>

> 截图里的会话内容是为演示生成的样例数据，不是真实练习记录；状态栏已裁掉，用户头像已打码。

---

## 一轮对话是怎么走的

1. 点「开始说英语」，麦克风打开，你直接说英文
2. 点「说完了」→ **本地**识别出你说的原话，一个字不改地打出来
3. 判定这句有没有问题：只改**会引起误解**的地方，能替换词就不重写整句
4. 给出「你说的 / 更自然的说法」对照，红色划掉错的部分，绿色给出改法，配一句中文说明为什么
5. 老师用标准发音把正确句子读一遍
6. **你必须自己再读一遍**，这轮才算过关——系统会比对第二次的识别结果和正确句子
7. 过了关，老师顺势问一个更具体的追问，把话头推回给你，接着聊

夹中文也算错：你说「No, no, no. 这段时间我脑子会 more clear up.」照样会被揪出来，并给出完整正确句。

---

## 功能

| | |
|---|---|
| **全本地语音** | SenseVoice int8 做识别，Piper 做合成，Silero VAD 切句。离线、不耗云、没有网络延迟 |
| **多老师、记忆独立** | Mike / Ryan / Stella / Lyi / 小李 / emma，音色和教法各不相同（有人话少直接，有人会停下来带读），每位老师的记忆各自独立 |
| **分层记忆** | 最近几轮原文 + 滚动摘要 + 学生画像，控制上下文长度，也控制花费 |
| **花费可见** | 输入 / 缓存命中 / 输出分别计价，能看单次和累计的 token 花费，单价可改 |
| **话题** | 内置话题库 + 热点两段式；联网出题默认关闭，想省钱可以一直关 |
| **零成本验证** | 不填 API Key 也能装、也能用：一按按钮，本地识别结果直接出，只有「讲解」那步提示还没填 Key |

---

## 直接装

到 [Releases](../../releases) 下载最新 APK（`Echo-v0.9.9-release.apk`，正式签名，可直接安装）。

- 首次启动会看到「正在准备语音模型 x%」：把 306 MB 模型从 assets 复制到应用私有目录，**只此一次**，约 30–60 秒
- 然后填接口地址和 API Key（见下），当然也可以先跳过
- ⚠️ 0.9.9 换成正式签名，和早先的 debug 包签名不同，**覆盖安装会失败**：先卸载旧版再装（旧版的会话记录会一并清掉，介意就先用「学习档案 → 导出上下文」备份）

---

## 配置大模型

任何 OpenAI 兼容的 `/chat/completions` 接口都能用，默认是 DeepSeek：

| 项 | 默认值 |
|---|---|
| 接口地址 | `https://api.deepseek.com/v1` |
| 模型 | `deepseek-flash` |

装好后在设置里粘贴你自己的 API Key。**Key 只存在这台手机的 SharedPreferences 里**，本仓库不含任何 Key，也不会上传到任何地方。

---

## 自己编译

### 环境

- JDK 17
- Android SDK Platform 35 + build-tools 35.0.0
- Gradle 8.9（或直接用仓库里的 `gradlew`）

工程用 AGP 8.7.2 + Kotlin 2.0.21 + Compose，`compileSdk 35 / minSdk 27`，只打 `arm64-v8a`。

```powershell
cd EchoApp
.\gradlew.bat assembleDebug
```

产物在 `EchoApp/app/build/outputs/apk/debug/app-debug.apk`。

### 语音模型要自己放（约 306 MB，不进仓库）

模型体积太大，没有放进版本库。按下面的路径放好，缺一个启动就会报错：

```
EchoApp/app/src/main/assets/models/
├── silero_vad.onnx            # VAD
├── sensevoice/
│   ├── model.int8.onnx        # ~228 MB
│   └── tokens.txt
└── piper/
    ├── model.onnx             # ~60 MB
    ├── tokens.txt
    └── espeak-ng-data/        # 音素数据
```

来源是 sherpa-onnx 官方预训练模型：SenseVoice（取 int8 那一份）与 Piper `en_US-lessac-medium`。国内可以从 hf-mirror 镜像下载。

### 原生库

sherpa-onnx 官方**不发布 AAR**，只发布预编译 `.so` 和一份 Kotlin API 源码。本仓库按官方支持的方式集成：`.so` 在 `app/src/main/jniLibs/arm64-v8a/`，Kotlin API 在 `com/k2fsa/sherpa/onnx/`。`build.gradle.kts` 里那条 AAR 依赖写成「文件存在才生效」，你自己编出 AAR 丢进 `app/libs/` 也能用。

---

## 目录

```
EchoApp/                        安卓工程
  app/src/main/java/com/echo/tutor/
    asr/                        本地语音识别（SenseVoice）
    tts/                        本地语音合成（Piper）
    llm/                        OpenAI 兼容客户端、提示词、计价
    data/                       Room 实体与 DAO
    ui/                         Compose 界面
  app/src/main/jniLibs/         sherpa-onnx 预编译 .so
docs/                           产品与工程文档
  01-…15-*.md                   按演进顺序编号，含每轮测试清单
  images/                       README 用截图
```

---

## 关于隐私与安全

- 语音**不上传**：识别和合成都在本机完成
- 只有「你这句话怎么改」这一段文本会发给你自己配置的大模型接口，用你自己的 Key、自己的账号
- 会话记录、学生画像、花费统计全部存在本机 Room 数据库
- 仓库里不含 API Key、不含个人会话记录、不含语音模型和安装包
- 请求走 HTTPS（OkHttp 默认信任链 + 主机名校验），Key 放在请求头，不进 URL 和日志
- 接口地址**只接受 https://**：填了 http 会在设置页标红，真正发起请求时也会被拦下
- API Key 在设置页默认打码，点「显示」才明文

完整的检查项、风险分级和整改建议见 [docs/16-安全审查-v0.9.8.md](docs/16-安全审查-v0.9.8.md)（0.9.9 已按其中 P0/P1 项整改，见文末「整改记录」）。

---

## 已知限制

- 只支持 `arm64-v8a`，模拟器和 32 位设备装不上
- 0.9.9 起是正式签名包，签名字节和 debug 包不同，切换时无法覆盖安装
- 首次启动的解压时间取决于闪存速度，低端机上可能超过一分钟

---

## 许可

目前没有附加开源许可证。在明确选择之前，默认保留所有权利。
