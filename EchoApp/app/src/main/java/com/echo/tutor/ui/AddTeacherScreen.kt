package com.echo.tutor.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.echo.tutor.data.PresetTeachers
import com.echo.tutor.data.TeacherEntity
import com.echo.tutor.llm.Topic
import com.echo.tutor.topic.TopicBank
import com.echo.tutor.tts.VoiceManager
import com.echo.tutor.tts.VoiceOption

/**
 * 添加一位老师，并给他选第一个话题。
 *
 * 两步，不自作聪明地合并：
 * 1. 选人（预设三位 / 自己起一个）
 * 2. 选第一个话题
 *
 * 为什么第二步非要选：这个 App 的每一条对话都是"一位老师 + 一个话题"。
 * 没有话题就没有开场白，也就没有一行能出现在首页——总不能让用户对着空白页说话。
 *
 * v0.8 起话题来源补齐成 11 类：8 个内置分类 + 场景 + **热点** + **自定义**。
 * 后两个以前只长在聊天页的「换话题」里，那个入口删掉之后搬到这里——**建对话时选**，
 * 之后聊天里不再换话题（跑题了老师跟着走就是了）。
 */
@Composable
fun AddTeacherScreen(
    teachers: List<TeacherEntity>,
    voiceOptions: List<VoiceOption>,
    readyVoices: Set<String>,
    downloadPct: Map<String, Int>,
    usable: Boolean,
    webEnabled: Boolean,
    busyTopic: Boolean,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onDownloadVoice: (String) -> Unit,
    onLoadTopics: (String, (List<Topic>) -> Unit) -> Unit,
    onSearchNews: (String, (List<Topic>) -> Unit) -> Unit,
    onDigestNews: (Topic, (Topic?, String?) -> Unit) -> Unit,
    onBuildCustom: (String, (Topic?, String?) -> Unit) -> Unit,
    onStartExisting: (Long, Topic) -> Unit,
    onStartNew: (String, String, Float, Int, Topic) -> Unit,
) {
    // 选中的老师：>0 表示已有老师，-1 表示自定义
    var picked by remember { mutableStateOf<Long?>(null) }
    var custom by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var voiceId by remember { mutableStateOf("local:lessac") }

    val cats = remember { TopicBank.categories + listOf("场景", "热点", "自定义") }
    var cat by remember { mutableStateOf(TopicBank.categories.first()) }
    var topics by remember { mutableStateOf<List<Topic>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var topic by remember { mutableStateOf<Topic?>(null) }

    // 已有老师按名字去重：预设里已经有 Ryan，用户不该能再加一个 Ryan
    val existingNames = remember(teachers) { teachers.map { it.name }.toSet() }

    fun loadTopic(c: String) {
        // 热点和自定义自带面板，不走"按分类取一批"
        if (c == "热点" || c == "自定义") return
        loading = true
        topic = null
        onLoadTopics(c) {
            topics = it
            loading = false
        }
    }

    LaunchedEffect(cat) { loadTopic(cat) }

    val canStart = topic != null && (custom || picked != null) &&
        (!custom || name.isNotBlank())

    Column(
        Modifier
            .fillMaxSize()
            .background(C.Bg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(40.dp).clickable { onBack() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    tint = C.InkSoft,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                "添加老师",
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = C.Ink
            )
        }
        HorizontalDivider(color = C.Line, thickness = 1.dp)

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 14.dp, bottom = 20.dp)
        ) {
            // ---------- 第 1 步：选老师 ----------
            StepTitle("1", "选一位老师", "每位老师的音色和教法不一样，记住的东西也各自独立")

            teachers.forEach { t ->
                // 预设里 Ryan 的音色要单独下载。没下就让他下，别让他选完发现
                // "说好的男声呢"——那正是这次改版想消灭的东西
                val ready = readyVoices.contains(t.voiceId)
                val pct = downloadPct[t.voiceId]
                TeacherCard(
                    name = t.name,
                    accent = t.accentZh,
                    desc = t.styleZh.take(46) + "…",
                    avatar = {
                        TeacherAvatar(t.id, t.avatarKey, t.name, 42.dp)
                    },
                    selected = !custom && picked == t.id,
                    ready = ready,
                    pct = pct,
                    onDownload = if (!ready && pct == null) {
                        { onDownloadVoice(t.voiceId) }
                    } else {
                        null
                    },
                    onClick = { custom = false; picked = t.id },
                )
                Spacer(Modifier.height(8.dp))
            }

            // 自定义
            Surface(
                onClick = { custom = true; picked = null },
                shape = RoundedCornerShape(14.dp),
                color = if (custom) C.AddBg else C.Card,
                border = BorderStroke(1.dp, if (custom) C.AddLine else C.Line),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(13.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(42.dp)
                                .background(C.EchoBg, RoundedCornerShape(21.dp)),
                            contentAlignment = Alignment.Center
                        ) { Text("＋", fontSize = 18.sp, color = C.Muted) }
                        Spacer(Modifier.width(11.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "自己加一位",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = C.Ink
                            )
                            Text(
                                "起个名字，选个音色",
                                fontSize = 11.sp,
                                color = C.Faint
                            )
                        }
                        if (custom) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = null,
                                tint = C.Add,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    if (custom) {
                        Spacer(Modifier.height(10.dp))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .background(C.Bg, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            if (name.isBlank()) {
                                Text("老师的名字，例如 Emma", fontSize = 12.5.sp, color = C.Faint)
                            }
                            BasicTextField(
                                value = name,
                                onValueChange = { name = it.take(12) },
                                singleLine = true,
                                textStyle = TextStyle(fontSize = 13.sp, color = C.Ink),
                                cursorBrush = SolidColor(C.User),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("音色", fontSize = 11.5.sp, color = C.Muted)
                        Spacer(Modifier.height(6.dp))
                        voiceOptions.forEach { v ->
                            VoiceRow(
                                v = v,
                                selected = voiceId == v.id,
                                ready = readyVoices.contains(v.id),
                                pct = downloadPct[v.id],
                                onPick = { voiceId = v.id },
                                onDownload = { onDownloadVoice(v.id) },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            // ---------- 第 2 步：选话题 ----------
            StepTitle("2", "选第一个话题", "他会用这个话题先跟你说一句")

            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                cats.forEach { c ->
                    val on = c == cat
                    Surface(
                        onClick = {
                            if (c == cat) return@Surface
                            cat = c
                            topic = null
                        },
                        shape = RoundedCornerShape(15.dp),
                        color = if (on) C.User else Color.White,
                        border = BorderStroke(1.dp, if (on) C.User else C.Line)
                    ) {
                        Text(
                            c,
                            fontSize = 12.sp,
                            color = if (on) Color.White else C.Muted,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            when (cat) {
                "热点" -> HotPane(
                    usable = usable,
                    webEnabled = webEnabled,
                    busy = busyTopic,
                    onSearch = onSearchNews,
                    onDigest = onDigestNews,
                    selected = topic,
                    onSelected = { topic = it },
                    onOpenSettings = onOpenSettings,
                )

                "自定义" -> CustomPane(
                    usable = usable,
                    busy = busyTopic,
                    onBuild = onBuildCustom,
                    selected = topic,
                    onSelected = { topic = it },
                    onOpenSettings = onOpenSettings,
                )

                else -> {
                    if (loading) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            horizontalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = C.User,
                                strokeWidth = 2.dp
                            )
                        }
                    } else {
                        topics.forEach { t ->
                            TopicCard(
                                t = t,
                                selected = topic?.id == t.id,
                                onClick = { topic = t },
                                taskZh = sceneTaskOf(t),
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        if (topics.isNotEmpty()) {
                            Text(
                                "点上方分类可以换一批。内置和场景不联网、不花钱，随便点多少条都一样。",
                                fontSize = 11.sp,
                                lineHeight = 17.sp,
                                color = C.Faint
                            )
                        }
                    }
                }
            }
        }

        // ---------- 底部开始 ----------
        Column(
            Modifier
                .fillMaxWidth()
                .background(Color.White)
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            HorizontalDivider(color = C.Line, thickness = 0.5.dp)
            Spacer(Modifier.height(10.dp))
            val label = when {
                custom && name.isBlank() -> "先给老师起个名字"
                topic == null -> "选一个话题"
                picked == null && !custom -> "选一位老师"
                else -> "开始对话"
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .background(
                        if (canStart) C.User else Color(0xFFC4C9D2),
                        RoundedCornerShape(24.dp)
                    )
                    .clickable(enabled = canStart) {
                        val t = topic ?: return@clickable
                        if (custom) {
                            onStartNew(name.trim(), voiceId, 0.9f, 1, t)
                        } else {
                            picked?.let { onStartExisting(it, t) }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun StepTitle(no: String, title: String, desc: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(18.dp)
                .background(C.User, RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(no, fontSize = 10.5.sp, color = Color.White, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.width(7.dp))
        Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = C.Ink)
    }
    Text(
        desc,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        color = C.Faint,
        modifier = Modifier.padding(start = 25.dp, top = 3.dp, bottom = 9.dp)
    )
}

@Composable
private fun TeacherCard(
    name: String,
    accent: String,
    desc: String,
    avatar: @Composable () -> Unit,
    selected: Boolean,
    ready: Boolean,
    pct: Int?,
    onDownload: (() -> Unit)?,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) C.AddBg else C.Card,
        border = BorderStroke(1.dp, if (selected) C.AddLine else C.Line),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            avatar()
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        name,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = C.Ink
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(accent, fontSize = 10.5.sp, color = C.Muted)
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    desc,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = C.Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                // 音色没就绪只有一种情况：要下载的本地音色还没下
                if (pct != null) {
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { pct / 100f },
                        modifier = Modifier.fillMaxWidth().height(3.dp),
                        color = C.User,
                        trackColor = C.Line,
                    )
                    Text(
                        "正在下载音色 $pct%",
                        fontSize = 10.5.sp,
                        color = C.User,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                } else if (!ready && onDownload != null) {
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier
                            .background(C.Bg, RoundedCornerShape(10.dp))
                            .clickable { onDownload() }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(
                            "这台手机还没有他的声音 · 点一下下载",
                            fontSize = 10.5.sp,
                            color = C.User
                        )
                    }
                }
            }
            if (selected) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = C.Add,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun VoiceRow(
    v: VoiceOption,
    selected: Boolean,
    ready: Boolean,
    pct: Int?,
    onPick: () -> Unit,
    onDownload: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { if (v.downloadable && !ready) onDownload() else onPick() }
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = { if (v.downloadable && !ready) onDownload() else onPick() },
            colors = RadioButtonDefaults.colors(selectedColor = C.User)
        )
        Column(Modifier.weight(1f)) {
            Text(v.label, fontSize = 12.5.sp, color = C.Ink)
            Text(
                when {
                    pct != null -> "正在下载 $pct%"
                    v.downloadable && !ready -> "点一下下载（${v.hint}）"
                    else -> v.hint
                },
                fontSize = 10.5.sp,
                color = if (pct != null) C.User else C.Faint
            )
            if (pct != null) {
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { pct / 100f },
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                    color = C.User,
                    trackColor = C.Line,
                )
            }
        }
        if (v.downloadable && !ready && pct == null) {
            Icon(
                Icons.Rounded.Download,
                contentDescription = null,
                tint = C.Muted,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
