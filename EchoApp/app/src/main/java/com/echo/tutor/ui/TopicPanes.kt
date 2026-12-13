package com.echo.tutor.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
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
import com.echo.tutor.llm.Topic
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 话题来源的三个面板：内置/场景的卡片、联网热点（两段式）、自己出题。
 *
 * v0.8 之前这套东西长在聊天页的「换话题」弹层里。那个入口按你的要求删掉了，
 * 现在唯一的用武之地是**新建对话**（选老师 → 选话题），所以抽成独立文件。
 */

// ---------------- 通用话题卡 ----------------

@Composable
fun TopicCard(
    t: Topic,
    selected: Boolean,
    onClick: () -> Unit,
    /** 场景类的"你的任务"单独一行，绿色 */
    taskZh: String = "",
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) C.AddBg else C.Card,
        border = BorderStroke(1.dp, if (selected) C.AddLine else C.Line),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    t.titleZh.ifBlank { t.category },
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = C.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (t.category == "场景") {
                    TinyTag("角色扮演", C.AddBg, C.Add)
                }
                if (t.sourceName.isNotBlank()) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        t.sourceName.take(12),
                        fontSize = 10.sp,
                        color = C.Faint,
                        maxLines = 1
                    )
                }
                if (selected) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        tint = C.Add,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            if (t.openingEn.isNotBlank()) {
                Spacer(Modifier.height(5.dp))
                Text(
                    "“${t.openingEn}”",
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    color = C.InkSoft,
                    fontStyle = FontStyle.Italic,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                if (t.openingZh.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        t.openingZh,
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        color = C.Muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (taskZh.isNotBlank()) {
                Spacer(Modifier.height(7.dp))
                Text("你的任务：$taskZh", fontSize = 11.sp, lineHeight = 16.sp, color = C.Add)
            }
        }
    }
}

/** sceneTaskZh 里塞了"学生演 X，你演 Y"的导演指令，界面上只留用户该关心的那一句 */
internal fun sceneTaskOf(t: Topic): String {
    if (t.sceneTaskZh.isBlank()) return ""
    return t.sceneTaskZh
        .substringAfter("学生的任务：", "")
        .substringAfter("想练：", "")
        .substringBefore("。不要")
        .trim()
}

@Composable
internal fun TinyTag(text: String, bg: Color, fg: Color) {
    Box(
        Modifier
            .background(bg, RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp)
    ) { Text(text, fontSize = 10.sp, color = fg) }
}

// ---------------- 联网热点（两段式） ----------------

/**
 * 第一步：写方向 → 联网找三条新闻（只有标题和摘要，**没有开场白**）。
 * 第二步：点中其中一条 → 联网把这条新闻的正文搜清楚 → 生成背景要点 + 开场白。
 *
 * 为什么非要两段：第一段里模型还没读过任何一条的正文，它写的开场白只能是猜的。
 * 你之前在首页看到的"新闻话题聊两句就跑偏"，根子就在这里。
 */
@Composable
fun HotPane(
    usable: Boolean,
    webEnabled: Boolean,
    busy: Boolean,
    onSearch: (String, (List<Topic>) -> Unit) -> Unit,
    onDigest: (Topic, (Topic?, String?) -> Unit) -> Unit,
    selected: Topic?,
    onSelected: (Topic) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val quick = listOf("AI 与工作", "手机数码", "电影综艺", "体育", "出行", "教育")

    var query by remember { mutableStateOf("") }
    var list by remember { mutableStateOf<List<Topic>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var digesting by remember { mutableStateOf(false) }
    var pickedId by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxWidth()) {
        if (!usable || !webEnabled) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = C.EchoBg,
                border = BorderStroke(1.dp, C.EchoLine),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        if (!usable) "要先填 API Key 才能联网" else "联网出题还没打开",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = C.Ink
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        "热点话题要现场搜新闻，一次约 1 分钱。内置的 120 条完全离线，随时能用。",
                        fontSize = 11.5.sp,
                        lineHeight = 18.sp,
                        color = C.Muted
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = onOpenSettings,
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = C.User),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 7.dp)
                    ) { Text("去设置里打开", fontSize = 12.5.sp) }
                }
            }
            return@Column
        }

        // ---- 方向输入 ----
        Box(
            Modifier
                .fillMaxWidth()
                .background(Color.White, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 11.dp)
        ) {
            if (query.isBlank()) {
                Text("想聊哪方面的新闻？例如：最近的 AI 芯片", fontSize = 12.5.sp, color = C.Faint)
            }
            BasicTextField(
                value = query,
                onValueChange = { query = it.take(40) },
                singleLine = true,
                textStyle = TextStyle(fontSize = 13.sp, color = C.Ink),
                cursorBrush = SolidColor(C.User),
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            quick.forEach { q ->
                Surface(
                    onClick = { query = q },
                    shape = RoundedCornerShape(14.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, C.Line)
                ) {
                    Text(
                        q,
                        fontSize = 11.5.sp,
                        color = C.Muted,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                if (searching) return@Button
                searching = true
                error = null
                list = emptyList()
                onSearch(query) { got ->
                    list = got
                    searching = false
                    searched = true
                }
            },
            enabled = !searching && !busy,
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            colors = ButtonDefaults.buttonColors(containerColor = C.User),
            shape = RoundedCornerShape(22.dp)
        ) {
            Text(
                if (searching) "正在联网找…" else "找三条可以聊的新闻",
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium
            )
        }

        if (searching) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    color = C.User,
                    strokeWidth = 2.dp
                )
                Spacer(Modifier.width(9.dp))
                Text("搜索 + 筛选，要等 3~6 秒", fontSize = 11.5.sp, color = C.Muted)
            }
        }

        if (searched && !searching && list.isEmpty()) {
            Text(
                "这次没找到合适的。换个说法再试，或者先用内置话题。",
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = C.Muted,
                modifier = Modifier.padding(top = 12.dp)
            )
        }

        // ---- 三条新闻 ----
        if (list.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Text(
                "选一条，他会去搜这条新闻的正文再开口",
                fontSize = 11.sp,
                color = C.Faint,
                modifier = Modifier.padding(bottom = 7.dp)
            )
            list.forEach { t ->
                val isPicked = pickedId == t.id
                NewsCard(
                    t = t,
                    selected = isPicked,
                    digesting = digesting && isPicked,
                    onClick = {
                        if (digesting) return@NewsCard
                        pickedId = t.id
                        error = null
                        digesting = true
                        onDigest(t) { done, err ->
                            digesting = false
                            if (done != null) {
                                onSelected(done)
                            } else {
                                pickedId = ""
                                error = err ?: "没抓到正文，换一条试试"
                            }
                        }
                    },
                )
                Spacer(Modifier.height(8.dp))
            }
        }

        error?.let {
            Text(it, fontSize = 11.5.sp, lineHeight = 17.sp, color = C.Del)
            Spacer(Modifier.height(6.dp))
        }

        // ---- 选定结果：开场白 + 背景要点 ----
        if (selected != null && selected.category == "热点" && selected.openingEn.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            ReadyCard(selected)
        }
    }
}

@Composable
private fun NewsCard(t: Topic, selected: Boolean, digesting: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) C.AddBg else C.Card,
        border = BorderStroke(1.dp, if (selected) C.AddLine else C.Line),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    t.titleZh,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = C.Ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (selected && !digesting) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        tint = C.Add,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            if (t.contextZh.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    t.contextZh,
                    fontSize = 11.5.sp,
                    lineHeight = 17.sp,
                    color = C.Muted,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(5.dp))
            Text(
                buildString {
                    if (t.sourceName.isNotBlank()) append(t.sourceName)
                    if (t.publishedAt > 0) {
                        if (isNotEmpty()) append(" · ")
                        append(
                            SimpleDateFormat("M月d日", Locale.CHINA).format(Date(t.publishedAt))
                        )
                    }
                    if (digesting) {
                        if (isNotEmpty()) append(" · ")
                        append("正在搜正文…")
                    }
                },
                fontSize = 10.sp,
                color = if (digesting) C.User else C.Faint
            )
        }
    }
}

// ---------------- 自己出题 ----------------

/**
 * 用户写一句中文 → 先让模型判断"他到底想聊什么" → 再围绕那个意图写开场白。
 *
 * 分析结果会显示在卡片上（「你想聊的是…」），这是给用户的一次校验机会：
 * 模型理解偏了，他一眼能看出来，重写就行，而不是进对话聊两句才发现不对。
 */
@Composable
fun CustomPane(
    usable: Boolean,
    busy: Boolean,
    onBuild: (String, (Topic?, String?) -> Unit) -> Unit,
    selected: Topic?,
    onSelected: (Topic) -> Unit,
    onOpenSettings: () -> Unit,
) {
    var input by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 88.dp)
                .background(Color.White, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 11.dp)
        ) {
            if (input.isBlank()) {
                Text(
                    "例如：跟房东商量提前退租 / 聊聊我最近在换工作\n说中文就行，越具体越好",
                    fontSize = 12.5.sp,
                    lineHeight = 19.sp,
                    color = C.Faint
                )
            }
            BasicTextField(
                value = input,
                onValueChange = { input = it.take(120) },
                textStyle = TextStyle(fontSize = 13.sp, color = C.Ink, lineHeight = 20.sp),
                cursorBrush = SolidColor(C.User),
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(9.dp))
        Button(
            onClick = {
                if (loading || input.isBlank()) return@Button
                loading = true
                error = null
                onBuild(input.trim()) { t, err ->
                    loading = false
                    if (t != null) onSelected(t) else error = err ?: "这次没生成出来"
                }
            },
            enabled = usable && !loading && !busy && input.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            colors = ButtonDefaults.buttonColors(containerColor = C.User),
            shape = RoundedCornerShape(22.dp)
        ) {
            Text(
                if (loading) "正在分析你想聊什么…" else "分析并生成开场白",
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium
            )
        }

        if (!usable) {
            Spacer(Modifier.height(8.dp))
            Text("自定义话题要走模型，得先在设置里填 Key。", fontSize = 11.5.sp, color = C.Muted)
            Text(
                "去设置",
                fontSize = 11.5.sp,
                color = C.User,
                modifier = Modifier
                    .clickable { onOpenSettings() }
                    .padding(top = 6.dp, bottom = 2.dp)
            )
        }

        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, fontSize = 11.5.sp, lineHeight = 17.sp, color = C.Del)
        }

        if (selected != null && selected.category == "自定义") {
            Spacer(Modifier.height(12.dp))
            ReadyCard(selected)
        } else if (!loading && input.isBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                "老师会先用这句话判断你想聊什么，再围绕它开口；之后几轮都贴着这个主题。",
                fontSize = 11.5.sp,
                lineHeight = 17.sp,
                color = C.Faint
            )
        }
    }
}

/** 已经选定的那条：开场白 + 背景/意图。用户在这里做最后一次确认 */
@Composable
private fun ReadyCard(t: Topic) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = C.AddBg,
        border = BorderStroke(1.dp, C.AddLine),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = C.Add,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    if (t.category == "热点") "已选定，他会这样开场" else "你想聊的是",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = C.Add
                )
            }
            Spacer(Modifier.height(7.dp))
            Text(
                t.openingEn,
                fontSize = 14.5.sp,
                lineHeight = 21.sp,
                color = C.Ink
            )
            if (t.openingZh.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(t.openingZh, fontSize = 11.5.sp, lineHeight = 17.sp, color = C.Muted)
            }
            if (t.contextZh.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = C.AddLine, thickness = 0.5.dp)
                Spacer(Modifier.height(8.dp))
                Text(
                    t.contextZh,
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                    color = C.InkSoft,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
