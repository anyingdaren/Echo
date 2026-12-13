package com.echo.tutor.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.echo.tutor.llm.Msg
import com.echo.tutor.session.Phase
import com.echo.tutor.session.UiState

@Composable
fun ChatScreen(
    s: UiState,
    hasPermission: Boolean,
    onBack: () -> Unit,
    onRequestPermission: () -> Unit,
    /** 用户点了「说完了」：把这一整段交出去 */
    onSubmit: () -> Unit,
    onDemo: () -> Unit,
    onRepeat: () -> Unit,
    onSkip: () -> Unit,
    onReplay: (String) -> Unit,
    onStop: () -> Unit,
    onToggleListen: () -> Unit,
    /** v0.9.4：回撤用户最后一句，重新说 */
    onUndo: () -> Unit = {},
    /** 换这位老师的头像。入口是顶栏和气泡上的老师头像（v0.8.3 从设置页搬过来） */
    onPickTeacherAvatar: () -> Unit = {},
) {
    var avatarSheet by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val openAvatar = { avatarSheet = true }

    // 背景铺满整屏（含状态栏/导航栏后面），内容再让出系统栏的高度。
    Box(
        Modifier
            .fillMaxSize()
            .background(C.Bg)
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            TopBar(s, onBack, openAvatar)
            MessageList(s, onReplay, openAvatar, onUndo)
            BottomBar(
                s = s,
                hasPermission = hasPermission,
                onRequestPermission = onRequestPermission,
                onSubmit = onSubmit,
                onDemo = onDemo,
                onRepeat = onRepeat,
                onSkip = onSkip,
                onStop = onStop,
                onToggleListen = onToggleListen,
            )
        }
        // v0.9.8：陪伴角色浮在右下角。纯视觉：没有点击层、不吃手势、不发声
        Box(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            Companion(
                s = s,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 10.dp, bottom = 122.dp)
            )
        }
    }

    if (avatarSheet) {
        AvatarSheet(
            who = s.teacherName.ifBlank { "老师" },
            onPick = { avatarSheet = false; onPickTeacherAvatar() },
            onReset = {
                avatarSheet = false
                AvatarStore.reset(ctx, AvatarStore.slotForTeacher(s.teacherId))
            },
            onDismiss = { avatarSheet = false },
        )
    }
}

@Composable
private fun TopBar(
    s: UiState,
    onBack: () -> Unit,
    onAvatarClick: () -> Unit,
) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 返回首页。聊天页是二级页，这个箭头必须一直在。48dp 触摸目标
            Box(
                Modifier
                    .size(48.dp)
                    .clickable { onBack() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    tint = C.InkSoft,
                    modifier = Modifier.size(20.dp)
                )
            }
            // 头像本身也是换头像的入口：点一下就问「换这张吗」
            Box(
                Modifier
                    .minimumInteractiveComponentSize()
                    .clickable { onAvatarClick() }
            ) {
                TeacherAvatar(s.teacherId, s.teacherAvatarKey, s.teacherName, 32.dp)
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    s.teacherName.ifBlank { "老师" },
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = C.Ink,
                    maxLines = 1
                )
                Text(
                    buildString {
                        append(s.topicTitle.ifBlank { s.topicName.ifBlank { "准备中" } })
                        if (s.summarizing) append(" · 记忆整理中")
                    },
                    fontSize = 12.sp,
                    color = C.Muted,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }

        }
        HorizontalDivider(color = C.Line, thickness = 1.dp)
    }
}

// 必须写成 ColumnScope 扩展：Modifier.weight 只在 ColumnScope 里才存在
@Composable
private fun ColumnScope.MessageList(
    s: UiState,
    onReplay: (String) -> Unit,
    onAvatarClick: () -> Unit,
    onUndo: () -> Unit = {},
) {
    val listState = rememberLazyListState()
    // 回撤入口只挂在"用户最后一句"上：回撤一次，上一句就变成最后一句，可以连着撤
    val lastUserIdx = s.messages.indexOfLast { it.type == Msg.Type.USER }

    // v0.9.3：点开一条会话直接落在最新一句，不让用户从头顶往下滑。
    // key 用 sessionId + "有没有消息"：换会话、或历史刚加载完那一刻各触发一次；
    // 聊天过程中消息一直非空，不会反复抢滚动位置
    LaunchedEffect(s.sessionId, s.messages.isNotEmpty()) {
        val total = s.messages.size
        if (total > 0) {
            listState.scrollToItem(total - 1)
            listState.scrollBy(Float.MAX_VALUE)
        }
    }

    // 流式回复时内容一直在变，靠 size 触发滚动会漏，所以把文本长度也算进 key
    val tailStamp = s.messages.size + s.liveText.length + s.replyText.length
    LaunchedEffect(tailStamp, s.phase) {
        val extra = if (s.replyText.isNotBlank() || s.liveText.isNotBlank()) 1 else 0
        val total = s.messages.size + extra
        if (total <= 0) return@LaunchedEffect
        // 已经在底部附近就跟着走；用户特意往上翻看旧内容时不要抢他的滚动位置
        val info = listState.layoutInfo
        val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
        val nearBottom = info.totalItemsCount == 0 || lastVisible >= info.totalItemsCount - 2
        if (nearBottom) {
            // 流式时每几毫秒就来一次，用瞬时滚动；animate 会被下一次调用打断，看着像抽搐
            if (s.replyText.isNotBlank() || s.liveText.isNotBlank()) {
                listState.scrollToItem(total - 1)
            } else {
                listState.animateScrollToItem(total - 1)
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        itemsIndexed(s.messages, key = { _, m -> m.id }) { i, m ->
            val prevSide = s.messages.getOrNull(i - 1)?.let { sideOf(it) } ?: -1
            val showAvatar = sideOf(m) != prevSide
            val tid = s.teacherId
            val tKey = s.teacherAvatarKey
            val tName = s.teacherName
            when (m.type) {
                Msg.Type.TUTOR -> TutorBubble(
                    m = m,
                    showAvatar = showAvatar,
                    teacherId = tid,
                    teacherAvatarKey = tKey,
                    teacherName = tName,
                    onAvatarClick = onAvatarClick,
                    onReplay = { onReplay(m.en) },
                )
                Msg.Type.USER -> UserBubble(
                    m, showAvatar,
                    canUndo = i == lastUserIdx,
                    onUndo = onUndo,
                )
                Msg.Type.HEARD -> HeardCard(m, showAvatar, tid, tKey, tName, onAvatarClick)
                Msg.Type.CORRECTION -> CorrectionCard(
                    m, showAvatar, tid, tKey, tName, onAvatarClick,
                    onReplay = { onReplay(m.corrected) },
                )
                Msg.Type.BADGE -> Badge(m)
            }
        }

        // 老师正在流式生成的那条
        if (s.replyText.isNotBlank()) {
            item(key = "streaming-reply") {
                TutorBubble(
                    m = Msg(
                        id = -1,
                        type = Msg.Type.TUTOR,
                        en = s.replyText,
                        zh = s.replyZh,
                    ),
                    showAvatar = true,
                    teacherId = s.teacherId,
                    teacherAvatarKey = s.teacherAvatarKey,
                    teacherName = s.teacherName,
                    onAvatarClick = onAvatarClick,
                    streaming = s.replying,
                    onReplay = { onReplay(s.replyText) },
                )
            }
        }

        // 用户正在说的话（实时字幕）
        if (s.liveText.isNotBlank()) {
            item(key = "live-caption") { LiveCaption(s.liveText) }
        }

        if (s.phase == Phase.WORKING && s.replyText.isBlank()) {
            item { TypingBubble() }
        }
    }
}

private fun sideOf(m: Msg): Int = when (m.type) {
    Msg.Type.USER -> 2
    Msg.Type.TUTOR, Msg.Type.HEARD, Msg.Type.CORRECTION -> 1
    Msg.Type.BADGE -> 0
}

@Composable
private fun TutorBubble(
    m: Msg,
    showAvatar: Boolean,
    teacherId: Long,
    teacherAvatarKey: String,
    teacherName: String,
    onAvatarClick: (() -> Unit)? = null,
    streaming: Boolean = false,
    onReplay: () -> Unit,
) {
    BubbleRow(
        mine = false,
        maxWidth = 292.dp,
        color = C.Card,
        borderColor = C.Line,
        showAvatar = showAvatar,
        teacherId = teacherId,
        teacherAvatarKey = teacherAvatarKey,
        teacherName = teacherName,
        onAvatarClick = onAvatarClick,
    ) {
        Text(
            m.en,
            fontSize = 17.sp,
            lineHeight = 26.sp,
            color = C.Ink,
            letterSpacing = (-0.15).sp
        )
        if (m.zh.isNotBlank()) {
            Spacer(Modifier.height(7.dp))
            Text(m.zh, fontSize = 12.5.sp, lineHeight = 19.sp, color = C.Muted)
        }
        if (!streaming) {
            Spacer(Modifier.height(9.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable { onReplay() }
            ) {
                Icon(
                    Icons.Rounded.VolumeUp,
                    contentDescription = null,
                    tint = C.Muted,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("重播", fontSize = 12.sp, color = C.Muted)
            }
        } else {
            Spacer(Modifier.height(6.dp))
            Text("正在说…", fontSize = 10.5.sp, color = C.Faint)
        }
    }
}

@Composable
private fun UserBubble(m: Msg, showAvatar: Boolean, canUndo: Boolean = false, onUndo: () -> Unit = {}) {
    BubbleRow(
        mine = true,
        maxWidth = 272.dp,
        color = C.User,
        showAvatar = showAvatar,
    ) {
        Text(
            m.text,
            fontSize = 17.sp,
            lineHeight = 26.sp,
            color = Color.White,
            letterSpacing = (-0.15).sp
        )
        if (canUndo) {
            Spacer(Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable { onUndo() }
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.Undo,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("回撤这句，重新说", fontSize = 12.sp, color = Color.White.copy(alpha = 0.85f))
            }
        }
    }
}

@Composable
private fun HeardCard(
    m: Msg,
    showAvatar: Boolean,
    teacherId: Long,
    teacherAvatarKey: String,
    teacherName: String,
    onAvatarClick: (() -> Unit)? = null,
) {
    BubbleRow(
        mine = false,
        maxWidth = 296.dp,
        color = C.EchoBg,
        borderColor = C.EchoLine,
        showAvatar = showAvatar,
        teacherId = teacherId,
        teacherAvatarKey = teacherAvatarKey,
        teacherName = teacherName,
        onAvatarClick = onAvatarClick,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("我听到的是", fontSize = 11.sp, color = C.Muted)
            if (m.heardUncertain) {
                Spacer(Modifier.width(6.dp))
                Text("· 不确定", fontSize = 11.sp, color = C.WarnInk)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text("“${m.text}”", fontSize = 14.sp, lineHeight = 21.sp, color = C.InkSoft)
        if (m.heardUncertain) {
            Spacer(Modifier.height(8.dp))
            Text("如果不是这个意思，直接再说一遍就好。", fontSize = 11.5.sp, color = C.WarnInk)
        }
    }
}

@Composable
private fun CorrectionCard(
    m: Msg,
    showAvatar: Boolean,
    teacherId: Long,
    teacherAvatarKey: String,
    teacherName: String,
    onAvatarClick: (() -> Unit)? = null,
    onReplay: () -> Unit = {},
) {
    // 三种原文，三种画法。这不是排版偏好，是"删除线"这件事本身的前提：
    // 删除线只有在"同一位置换个说法"时才成立。中文原句里没有可对齐的英文位置，
    // 划掉两个中文词就变成"只有这两处错了、其余都对"，而实际上整句都要换成英文。
    val hasHan = m.original.any { it.isHan() }
    val hasLatin = m.original.any { it.isAsciiLetter() }
    /** 整句都不是英文：整句给说法，不划任何字 */
    val wholeRewrite = hasHan && !hasLatin
    /** 中英混排：只划中文那几段，这个对照是成立的 */
    val mixed = hasHan && hasLatin

    val fromWords = if (wholeRewrite) emptyList() else m.diffs.map { it.from }
    val toWords = if (wholeRewrite) emptyList() else m.diffs.map { it.to }

    val title = when {
        wholeRewrite -> "这句用英文这样说"
        mixed -> "中文部分换成英文"
        else -> "${m.diffs.size} 处可以更自然"
    }

    BubbleRow(
        mine = false,
        maxWidth = 300.dp,
        color = C.Card,
        borderColor = C.Line,
        showAvatar = showAvatar,
        teacherId = teacherId,
        teacherAvatarKey = teacherAvatarKey,
        teacherName = teacherName,
        onAvatarClick = onAvatarClick,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(6.dp)
                    .background(C.Warn, CircleShape)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                title,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = C.WarnInk
            )
        }
        Spacer(Modifier.height(10.dp))

        if (wholeRewrite) {
            // 原话原样引用，一个字都不划：它没错，只是不是英文
            Text(
                "“${m.original}”",
                fontSize = 14.5.sp,
                lineHeight = 22.sp,
                color = C.Muted
            )
            Spacer(Modifier.height(9.dp))
            Text(
                m.corrected,
                fontSize = 17.sp,
                lineHeight = 26.sp,
                color = C.Ink
            )
        } else {
            Text(
                highlight(m.original, fromWords, C.Del, strike = true),
                fontSize = 15.sp,
                lineHeight = 23.sp,
                color = C.Muted
            )
            Spacer(Modifier.height(6.dp))
            Text(
                highlight(m.corrected, toWords, C.Add, strike = false),
                fontSize = 16.sp,
                lineHeight = 24.sp,
                color = C.Ink
            )
        }

        if (m.correctedZh.isNotBlank()) {
            Spacer(Modifier.height(5.dp))
            Text(m.correctedZh, fontSize = 12.5.sp, lineHeight = 19.sp, color = C.Muted)
        }

        if (m.reason.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = C.Line, thickness = 1.dp)
            Spacer(Modifier.height(10.dp))
            Text(m.reason, fontSize = 12.5.sp, lineHeight = 19.sp, color = C.InkSoft)
        }

        // v0.9.1：改后的这句随时能再听。连续收音模式下底部没有「听示范」按钮，
        // 没有这一行的话，自动示范播完就再也听不到第二遍了
        Spacer(Modifier.height(4.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clickable { onReplay() }
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.VolumeUp,
                contentDescription = null,
                tint = C.Muted,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text("重播这句", fontSize = 12.sp, color = C.Muted)
        }
    }
}

@Composable
private fun Badge(m: Msg) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = if (m.badgeOk) C.AddBg else Color(0xFFFFF9E8),
            border = BorderStroke(1.dp, if (m.badgeOk) C.AddLine else Color(0xFFEBD9A8))
        ) {
            Text(
                m.text,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = if (m.badgeOk) C.Add else C.WarnInk,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
            )
        }
    }
}

/** 用户正在说的话。白卡 + 发丝线 + 呼吸绿点：和已提交的藏青实心气泡是两种"形态"，
 *  不再只差明度——一眼能分出"还没定稿"和"已经交出去" */
@Composable
private fun LiveCaption(text: String) {
    val t = rememberInfiniteTransition(label = "live")
    val a by t.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(600), RepeatMode.Reverse),
        label = "la"
    )

    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.Top
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp, 16.dp, 5.dp, 16.dp),
            color = C.Card,
            border = BorderStroke(1.dp, C.Line),
            modifier = Modifier.widthIn(max = 272.dp)
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                Text(
                    text,
                    fontSize = 16.sp,
                    lineHeight = 24.sp,
                    color = C.InkSoft,
                    fontStyle = FontStyle.Italic
                )
                Spacer(Modifier.height(5.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(5.dp)
                            .alpha(a)
                            .background(C.Add, CircleShape)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text("正在听…", fontSize = 11.sp, color = C.Muted)
                }
            }
        }
        Spacer(Modifier.width(6.dp))
        Box(Modifier.width(34.dp)) { StudentAvatar(34.dp) }
    }
}

@Composable
private fun TypingBubble() {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        Surface(
            shape = RoundedCornerShape(16.dp, 16.dp, 16.dp, 5.dp),
            color = C.Card,
            border = BorderStroke(1.dp, C.Line)
        ) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val t = rememberInfiniteTransition(label = "dots")
                repeat(3) { i ->
                    val a by t.animateFloat(
                        initialValue = 0.25f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(700, delayMillis = i * 160),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "d$i"
                    )
                    Box(
                        Modifier
                            .size(6.dp)
                            .alpha(a)
                            .background(Color(0xFFC4C0B7), CircleShape)
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomBar(
    s: UiState,
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    onSubmit: () -> Unit,
    onDemo: () -> Unit,
    onRepeat: () -> Unit,
    onSkip: () -> Unit,
    onStop: () -> Unit,
    onToggleListen: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .padding(top = 8.dp, bottom = 14.dp)
    ) {
        if (!hasPermission) {
            ChunkyButton(
                label = "先允许使用麦克风",
                onClick = onRequestPermission,
                modifier = Modifier.fillMaxWidth()
            )
            return@Column
        }

        // 连续模式下，除了老师正在出声，其余状态都归"我在听"这一个界面。
        // 否则一出现批改卡就跳回"听示范/说一遍"，一次聊天的沉浸感会被打断三次。
        when {
            s.listening && s.phase != Phase.DEMOING && s.phase != Phase.TUTOR_SPEAKING ->
                ListenBar(s, onSubmit)

            s.phase == Phase.REVIEW -> {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onDemo,
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, C.Line)
                    ) {
                        Text(
                            "听示范",
                            color = C.InkSoft,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    ChunkyButton("说一遍", onRepeat, Modifier.weight(1f))
                }
                Spacer(Modifier.height(2.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { onSkip() },
                    contentAlignment = Alignment.Center
                ) {
                    Text("跳过", fontSize = 13.sp, color = C.Muted)
                }
            }

            s.phase == Phase.DEMOING || s.phase == Phase.TUTOR_SPEAKING -> {
                Text(
                    if (s.phase == Phase.DEMOING) "正在播放示范…" else "老师正在说…",
                    fontSize = 12.sp,
                    color = C.Muted,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    textAlign = TextAlign.Center
                )
                OutlinedButton(
                    onClick = onStop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, C.Line)
                ) { Text("停止播放", color = C.InkSoft, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
            }

            else -> {
                val busy = s.phase == Phase.WORKING
                // v0.9.0：提示行删掉，按钮自己说话；一屏只有一个主 CTA
                ChunkyButton(
                    label = when {
                        busy -> "识别中…"
                        s.phase == Phase.REPEATING -> "再说一遍"
                        else -> "开始说英语"
                    },
                    enabled = !busy,
                    onClick = onToggleListen,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/** 连续收音时的那一条：只报状态（我在听/我在想），提交由用户自己点。
 *  v0.9.0 起底部不再有"结束这次对话"——退出走顶栏返回，误触区消失 */
@Composable
private fun ListenBar(s: UiState, onSubmit: () -> Unit) {
    // WORKING 时不亮绿：麦克风这时是关着的，亮绿会让人以为正在录
    val busy = s.phase == Phase.WORKING
    val hot = s.micHot && !busy

    val t = rememberInfiniteTransition(label = "listen-dot")
    val a by t.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "listen-dot-a"
    )
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(6.dp)
                .alpha(if (hot) a else 1f)
                .background(if (hot) C.Add else C.Faint, CircleShape)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            if (busy) "我在想…" else "我在听",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (hot) C.Add else C.Muted
        )
    }
    ChunkyButton(
        label = if (busy) "等老师说完" else "说完了",
        enabled = !busy,
        onClick = onSubmit,
        icon = Icons.Rounded.Check,
        modifier = Modifier.fillMaxWidth()
    )
}

/** 汉字（含扩展 A 与「〇」）。批改卡的画法要靠它判断"这句到底是不是英文" */
private fun Char.isHan(): Boolean =
    this in '\u3400'..'\u4DBF' || this in '\u4E00'..'\u9FFF' || this == '\u3007'

/** 拉丁字母。只认 ASCII：全角英文字母在识别结果里几乎不会出现，不必特殊照顾 */
private fun Char.isAsciiLetter(): Boolean = this in 'a'..'z' || this in 'A'..'Z'

/** 把 targets 在 text 里标出来；strike=true 用于原句，false 用于改后 */
private fun highlight(
    text: String,
    targets: List<String>,
    color: Color,
    strike: Boolean,
): AnnotatedString = buildAnnotatedString {
    if (targets.isEmpty()) {
        append(text)
        return@buildAnnotatedString
    }
    val lower = text.lowercase()
    val hits = ArrayList<IntArray>()
    for (t in targets) {
        if (t.isBlank()) continue
        val needle = t.lowercase()
        var idx = lower.indexOf(needle)
        while (idx >= 0) {
            hits.add(intArrayOf(idx, idx + needle.length))
            idx = lower.indexOf(needle, idx + needle.length)
        }
    }
    if (hits.isEmpty()) {
        append(text)
        return@buildAnnotatedString
    }
    hits.sortBy { it[0] }

    var cursor = 0
    for (h in hits) {
        if (h[0] < cursor) continue
        append(text.substring(cursor, h[0]))
        withStyle(
            SpanStyle(
                color = color,
                textDecoration = if (strike) TextDecoration.LineThrough else null,
                fontWeight = if (strike) FontWeight.Normal else FontWeight.Medium
            )
        ) {
            append(text.substring(h[0], h[1]))
        }
        cursor = h[1]
    }
    if (cursor < text.length) append(text.substring(cursor))
}
