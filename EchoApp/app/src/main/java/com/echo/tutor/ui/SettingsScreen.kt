package com.echo.tutor.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.echo.tutor.core.Settings
import com.echo.tutor.session.UiState
import com.echo.tutor.session.UsageStats
import com.echo.tutor.tts.VoiceOption

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    s: UiState,
    voices: List<VoiceOption>,
    cacheBytes: Long,
    onBack: () -> Unit,
    onSave: (Settings) -> Unit,
    onTest: ((Boolean, String) -> Unit) -> Unit,
    onDownloadVoice: (String) -> Unit,
    onDeleteVoice: (String) -> Unit,
    onPreview: (String, (Boolean) -> Unit) -> Unit,
    onExportContext: ((String) -> Unit) -> Unit,
    onUsage: ((UsageStats) -> Unit) -> Unit,
    onClearUsage: () -> Unit,
    onClearAll: () -> Unit,
    onClearCache: () -> Unit,
) {
    var draft by remember { mutableStateOf(s.settings) }
    var testResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var previewing by remember { mutableStateOf(false) }
    var stats by remember { mutableStateOf(UsageStats()) }
    var confirmClear by remember { mutableStateOf(false) }
    var contextText by remember { mutableStateOf<String?>(null) }

    fun apply(next: Settings) {
        draft = next
        onSave(next)
    }

    LaunchedEffect(Unit) { onUsage { stats = it } }

    Box(Modifier.fillMaxSize().background(C.Bg)) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {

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
                Text("设置", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = C.Ink)
            }
            HorizontalDivider(color = C.Line, thickness = 1.dp)

            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(top = 14.dp, bottom = 30.dp)
            ) {

                // ---------- 接口 ----------
                Section("接口") {
                    Field("接口地址", draft.apiBase) { apply(draft.copy(apiBase = it)) }
                    if (!draft.baseSecure) {
                        // 只在填了非法地址时才唠叨；默认值是 https，正常用户永远看不到这行
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "必须以 https:// 开头，否则请求会被拦下——明文 http 会让 Key 和对话内容被读走。",
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = C.Del
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Field("API Key", draft.apiKey, password = true) { apply(draft.copy(apiKey = it)) }
                    Spacer(Modifier.height(10.dp))
                    Field("模型名", draft.model) { apply(draft.copy(model = it)) }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "现行是 deepseek-flash。旧名 deepseek-chat 已于 2026-07 下线，填了会报 400。",
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        color = C.Muted
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = { testResult = null; onTest { ok, msg -> testResult = ok to msg } },
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, C.Line)
                        ) { Text("测试连接", fontSize = 13.sp, color = C.User) }
                        Spacer(Modifier.width(10.dp))
                        testResult?.let { (ok, msg) ->
                            Text(
                                (if (ok) "✓ " else "✕ ") + msg.take(60),
                                fontSize = 11.5.sp,
                                color = if (ok) C.Add else C.Del,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }

                // ---------- 声音 ----------
                Section("声音") {
                    voices.forEach { v ->
                        val selected = draft.voiceId == v.id
                        val ready = s.readyVoices.contains(v.id)
                        val pct = s.downloadPct[v.id]

                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (v.downloadable && !ready) onDownloadVoice(v.id)
                                    else apply(draft.copy(voiceId = v.id))
                                }
                                .padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = {
                                    if (v.downloadable && !ready) onDownloadVoice(v.id)
                                    else apply(draft.copy(voiceId = v.id))
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = C.User)
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    v.label,
                                    fontSize = 13.5.sp,
                                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                    color = C.Ink
                                )
                                Text(
                                    when {
                                        pct != null -> "正在下载 $pct%"
                                        v.downloadable && !ready -> v.hint + " · 点一下开始下载"
                                        !v.offline -> v.hint
                                        else -> v.hint
                                    },
                                    fontSize = 11.5.sp,
                                    color = if (pct != null) C.User else C.Muted
                                )
                                if (pct != null) {
                                    Spacer(Modifier.height(5.dp))
                                    LinearProgressIndicator(
                                        progress = { pct / 100f },
                                        modifier = Modifier.fillMaxWidth().height(3.dp),
                                        color = C.User,
                                        trackColor = C.Line,
                                    )
                                }
                            }
                            if (v.downloadable && ready && !selected) {
                                Text(
                                    "删除",
                                    fontSize = 11.5.sp,
                                    color = C.Del,
                                    modifier = Modifier
                                        .clickable { onDeleteVoice(v.id) }
                                        .padding(start = 10.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Text("语速", fontSize = 12.5.sp, color = C.Muted)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Slider(
                            value = draft.voiceSpeed,
                            onValueChange = { apply(draft.copy(voiceSpeed = it)) },
                            valueRange = 0.7f..1.1f,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            String.format("%.2f", draft.voiceSpeed),
                            fontSize = 12.5.sp,
                            color = C.InkSoft
                        )
                    }
                    Text(
                        "跟读建议 0.85~0.90。云端音色没有语速参数，是在播放端变速，听感略有差别。",
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        color = C.Muted
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "注意：对话里真正用的音色跟着「老师」走，不跟这里。" +
                            "这里改的是默认值和试听用的那个；想换某位老师的声音，" +
                            "去首页给他新开一条对话时重选音色。",
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        color = C.Faint
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            if (!previewing) {
                                previewing = true
                                onPreview("So, what did you do last weekend?") { previewing = false }
                            }
                        },
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, C.Line)
                    ) {
                        Text(
                            if (previewing) "正在播放…" else "用这个音色试听",
                            fontSize = 13.sp,
                            color = C.User
                        )
                    }
                }

                // ---------- 教学 ----------
                Section("教学") {
                    RowTitle("严格度")
                    ChoiceRow(
                        options = listOf("只改会误解的" to 0, "也能改不地道的" to 1),
                        selected = draft.strictness,
                    ) { apply(draft.copy(strictness = it)) }
                }

                // ---------- 记忆 ----------
                Section("记忆") {
                    RowTitle("发给模型的最近对话")
                    ChoiceRow(
                        options = listOf("3 轮" to 3, "4 轮" to 4, "6 轮" to 6),
                        selected = draft.recentTurns,
                    ) { apply(draft.copy(recentTurns = it)) }
                    Text(
                        "更早的会自动压成摘要。轮数越少，缓存命中率越高、越省钱。",
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        color = C.Muted
                    )

                    Spacer(Modifier.height(10.dp))
                    SwitchRow(
                        title = "学生画像",
                        desc = "跨会话记住你的常犯错误，批改时重点看这些",
                        checked = draft.profileEnabled,
                    ) { apply(draft.copy(profileEnabled = it)) }

                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { onExportContext { contextText = it } },
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, C.Line)
                    ) { Text("导出当前上下文", fontSize = 13.sp, color = C.User) }
                    Text(
                        "导出真正发给模型的那段文字。AI 突然「不记得了」时用它排查。",
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        color = C.Muted,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }

                // ---------- 花费 ----------
                Section("花费") {
                    MetricRow("本次会话", "${stats.total} tokens")
                    MetricRow("输入 / 输出", "${stats.prompt} / ${stats.completion}")
                    MetricRow(
                        "缓存命中",
                        if (stats.prompt > 0) String.format("%.0f%%", stats.cacheHitRate * 100) else "—"
                    )
                    MetricRow("联网搜索", "${stats.search} 次")
                    MetricRow("云端语音", "${stats.ttsChars} 字符")
                    MetricRow("调用次数", "${stats.calls} 次")
                    MetricRow("估算花费", String.format("≈ ¥%.4f", stats.cost))

                    Text(
                        "token 数是接口返回的硬数据，金额只是估算：单价会变、有缓存折扣。",
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        color = C.Muted,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Row {
                        OutlinedButton(
                            onClick = onClearUsage,
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, C.Line)
                        ) { Text("清空统计", fontSize = 12.5.sp, color = C.Muted) }
                    }
                }

                // ---------- 话题 ----------
                Section("话题") {
                    SwitchRow(
                        title = "允许联网出题",
                        desc = "官方联网搜索，一条话题约 1 分钱，需要等 2~4 秒",
                        checked = draft.webSearchEnabled,
                    ) { apply(draft.copy(webSearchEnabled = it)) }
                }

                // ---------- 数据 ----------
                Section("数据") {
                    Text(
                        "语音缓存 ${fmtBytes(cacheBytes)} · 会话只存在这台手机上，不会上传",
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        color = C.Muted
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = onClearCache,
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, C.Line)
                        ) { Text("清空语音缓存", fontSize = 12.5.sp, color = C.Muted) }

                        OutlinedButton(
                            onClick = { confirmClear = true },
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, C.Line)
                        ) { Text("清空所有记录", fontSize = 12.5.sp, color = C.Del) }
                    }
                }

                // ---------- 关于 ----------
                Section("关于") {
                    Text("Echo 0.7.0 · 安卓单端", fontSize = 12.sp, color = C.InkSoft)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "识别 SenseVoice（sherpa-onnx，Apache-2.0）· 合成 Piper（Apache-2.0）· 讲解走云端 LLM",
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        color = C.Muted
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "本机不联网时，除批改外的功能都能用。",
                        fontSize = 11.5.sp,
                        color = C.Muted
                    )
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清空所有记录？", fontSize = 16.sp) },
            text = {
                Text(
                    "全部会话、消息、老师、学生画像和统计都会被永久删除，不能恢复。" +
                        "老师会重置回初始的三位（Mike / Ryan / Stella）。",
                    fontSize = 13.sp,
                    lineHeight = 20.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmClear = false; onClearAll() }) {
                    Text("清空", color = C.Del)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("取消", color = C.Muted) }
            },
        )
    }

    contextText?.let { text ->
        AlertDialog(
            onDismissRequest = { contextText = null },
            title = { Text("当前上下文", fontSize = 15.sp) },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(text, fontSize = 11.5.sp, lineHeight = 17.sp, color = C.InkSoft)
                }
            },
            confirmButton = {
                TextButton(onClick = { contextText = null }) { Text("关闭") }
            },
        )
    }
}

// ---------------- 小组件 ----------------

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.padding(bottom = 18.dp)) {
        Text(
            title,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = C.Muted,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color.White,
            border = BorderStroke(1.dp, C.Line),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(14.dp)) { content() }
        }
    }
}

@Composable
private fun RowTitle(t: String) {
    Text(t, fontSize = 13.sp, color = C.InkSoft)
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun Field(label: String, value: String, password: Boolean = false, onChange: (String) -> Unit) {
    // 输入框默认打码，点「显示」才明文——别人在旁边瞥一眼、或者手滑截图都带不走 Key
    var revealed by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, fontSize = 12.sp) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        textStyle = LocalTextStyle.current.copy(fontSize = 13.sp),
        shape = RoundedCornerShape(10.dp),
        visualTransformation =
            if (password && !revealed) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (password) KeyboardType.Password else KeyboardType.Uri,
            imeAction = ImeAction.Done
        ),
        trailingIcon = {
            if (password) {
                Text(
                    if (revealed) "隐藏" else "显示",
                    fontSize = 12.sp,
                    color = C.User,
                    modifier = Modifier
                        .clickable { revealed = !revealed }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        },
    )
}

@Composable
private fun ChoiceRow(options: List<Pair<String, Int>>, selected: Int, onPick: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (label, value) ->
            val on = selected == value
            Surface(
                onClick = { onPick(value) },
                shape = RoundedCornerShape(18.dp),
                color = if (on) C.AddBg else Color.White,
                border = BorderStroke(1.dp, if (on) C.AddLine else C.Line)
            ) {
                Text(
                    label,
                    fontSize = 12.5.sp,
                    color = if (on) C.Add else C.Muted,
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp)
                )
            }
        }
    }
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun SwitchRow(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, color = C.Ink)
            Text(desc, fontSize = 11.5.sp, lineHeight = 16.sp, color = C.Muted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = C.Add)
        )
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 12.5.sp, color = C.Muted, modifier = Modifier.weight(1f))
        Text(value, fontSize = 12.5.sp, color = C.InkSoft)
    }
}

private fun fmtBytes(b: Long): String = when {
    b >= 1024 * 1024 -> String.format("%.1f MB", b / 1024.0 / 1024.0)
    b >= 1024 -> String.format("%.0f KB", b / 1024.0)
    else -> "$b B"
}
