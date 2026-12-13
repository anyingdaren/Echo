package com.echo.tutor.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.echo.tutor.data.EchoRepo
import com.echo.tutor.data.PresetTeachers
import com.echo.tutor.data.SessionEntity
import com.echo.tutor.data.TeacherEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 首页：会话列表。排版照微信来。
 *
 * 一行只放两行字，和微信一样：
 *   第一行  老师名 ·············· 时间
 *   第二行  话题签  预览文字 ····· 状态签
 *
 * 为什么话题签挪到第二行：它原来挤在第一行名字右边，一行里塞了名字、话题、时间、⋮，
 * 四个东西抢同一行的横向空间，字号被迫压到 14sp / 11.5sp，整页看着发灰。
 * 微信一行只有"名字 + 时间"，所以名字能放到 17sp。我们要保留话题，就让它去第二行开头。
 *
 * 行尾那个 ⋮ 也删了：微信没有。导出和删除都在长按菜单里。
 */
@Composable
fun HomeScreen(
    sessions: List<SessionEntity>,
    teachers: List<TeacherEntity>,
    onOpen: (Long) -> Unit,
    onAddTeacher: () -> Unit,
    onDeleteSession: (Long) -> Unit,
    onExportSession: (Long) -> Unit,
    onProfile: () -> Unit,
    onSettings: () -> Unit,
    onUsage: () -> Unit,
    /** 换我自己的头像。v0.8.3 起入口就在右上角这张脸上 */
    onPickMyAvatar: () -> Unit = {},
) {
    val byId = remember(teachers) { teachers.associateBy { it.id } }
    val ctx = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    var avatarSheet by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<SessionEntity?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .background(C.Bg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // ---------- 顶栏：标题左对齐（Duolingo 式粗标题），右侧 ＋ 和我的头像 ----------
        Box(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
        ) {
            Text(
                "Echo",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = C.Ink,
                modifier = Modifier.align(Alignment.CenterStart)
            )
            Row(
                Modifier.align(Alignment.CenterEnd),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 48dp 触摸目标，里面是 32dp 的圆
                Box(
                    Modifier
                        .size(48.dp)
                        .clickableNoRipple(onAddTeacher),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier
                            .size(32.dp)
                            .background(C.User, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = "添加老师",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Box {
                    Box(
                        Modifier
                            .minimumInteractiveComponentSize()
                            .clickableNoRipple { menuOpen = true }
                    ) {
                        StudentAvatar(32.dp)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("更换头像", fontSize = 13.5.sp) },
                            onClick = { menuOpen = false; avatarSheet = true }
                        )
                        DropdownMenuItem(
                            text = { Text("学习档案", fontSize = 13.5.sp) },
                            onClick = { menuOpen = false; onProfile() }
                        )
                        DropdownMenuItem(
                            text = { Text("花费统计", fontSize = 13.5.sp) },
                            onClick = { menuOpen = false; onUsage() }
                        )
                        DropdownMenuItem(
                            text = { Text("设置", fontSize = 13.5.sp) },
                            onClick = { menuOpen = false; onSettings() }
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = C.Line, thickness = 0.5.dp)

        if (sessions.isEmpty()) {
            EmptyHome(onAddTeacher)
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(sessions, key = { it.id }) { s ->
                    SessionRow(
                        s = s,
                        teacher = byId[s.teacherId],
                        onClick = { onOpen(s.id) },
                        onExport = { onExportSession(s.id) },
                        onDelete = { confirmDelete = s },
                    )
                }
            }
        }
    }

    if (avatarSheet) {
        AvatarSheet(
            who = "我",
            onPick = { avatarSheet = false; onPickMyAvatar() },
            onReset = { avatarSheet = false; AvatarStore.reset(ctx, AvatarStore.STUDENT) },
            onDismiss = { avatarSheet = false },
        )
    }

    confirmDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("删除这条对话？", fontSize = 16.sp) },
            text = {
                Text(
                    "「${target.titleZh.ifBlank { target.category }}」的全部消息都会永久删除，不能恢复。" +
                        "这位老师记住的东西不会跟着没。",
                    fontSize = 13.sp,
                    lineHeight = 20.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteSession(target.id)
                    confirmDelete = null
                }) { Text("删除", color = C.Del) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("取消", color = C.Muted) }
            },
        )
    }
}

/** 一条会话。长按出菜单，没有行尾按钮 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SessionRow(
    s: SessionEntity,
    teacher: TeacherEntity?,
    onClick: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val p = previewOf(s)
    val tutorial = s.category == PresetTeachers.TUTORIAL_CATEGORY

    Box {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = onClick,
                        onLongClick = { menu = true },
                    )
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.Top
            ) {
                TeacherAvatar(
                    teacherId = teacher?.id ?: 0L,
                    avatarKey = teacher?.avatarKey ?: "custom",
                    name = teacher?.name ?: "?",
                    size = 48.dp,
                )
                Spacer(Modifier.width(12.dp))

                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            teacher?.name ?: "未知老师",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = C.Ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            relativeTime(s.updatedAt),
                            fontSize = 12.sp,
                            color = C.Faint,
                            maxLines = 1
                        )
                    }
                    Spacer(Modifier.height(5.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SmallTag(
                            s.titleZh.ifBlank { s.category }.take(12),
                            if (tutorial) C.AddBg to C.Add else Color(0xFFF1EFEA) to C.Muted,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            p.first,
                            fontSize = 14.sp,
                            color = C.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        p.second?.let { label ->
                            Spacer(Modifier.width(6.dp))
                            SmallTag(label, statusColors(s.lastPreviewState))
                        }
                    }
                }
            }
            HorizontalDivider(
                color = C.Line,
                thickness = 0.5.dp,
                modifier = Modifier.padding(start = 76.dp)
            )
        }

        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text("导出对话", fontSize = 13.5.sp) },
                onClick = { menu = false; onExport() }
            )
            DropdownMenuItem(
                text = { Text("删除对话", fontSize = 13.5.sp, color = C.Del) },
                onClick = { menu = false; onDelete() }
            )
        }
    }
}

/** 预览行：文字 + 右侧状态签（null 表示不加签） */
private fun previewOf(s: SessionEntity): Pair<String, String?> {
    val text = s.lastPreview.ifBlank { "还没开始" }
    return when (s.lastPreviewState) {
        EchoRepo.PREVIEW_MINE -> "你：$text" to null
        EchoRepo.PREVIEW_PENDING -> "你：$text" to "待跟读"
        EchoRepo.PREVIEW_PASSED -> "你：$text" to "已跟读"
        EchoRepo.PREVIEW_SKIPPED -> "你：$text" to "已跳过"
        else -> text to null
    }
}

private fun statusColors(state: String): Pair<Color, Color> = when (state) {
    EchoRepo.PREVIEW_PENDING -> C.WarnBg to C.WarnInk
    EchoRepo.PREVIEW_PASSED -> C.AddBg to C.Add
    else -> Color(0xFFF1EFEA) to C.Muted
}

@Composable
private fun SmallTag(text: String, colors: Pair<Color, Color>) {
    Box(
        Modifier
            .background(colors.first, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = colors.second,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** 一条对话都没有时的引导。理论上只有用户手动删光了才会看到 */
@Composable
private fun EmptyHome(onAddTeacher: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 30.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("还没有对话", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = C.Ink)
        Spacer(Modifier.height(8.dp))
        Text(
            "加一位老师，选一个话题，他就会先跟你说第一句。",
            fontSize = 14.sp,
            lineHeight = 21.sp,
            color = C.Muted,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        ChunkyButton(
            label = "添加老师",
            onClick = onAddTeacher,
            icon = Icons.Rounded.Add,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** 点一下就有反馈、但不想要水波纹的地方用它 */
@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier =
    this.then(
        Modifier.combinedClickable(
            interactionSource = null,
            indication = null,
            onClick = onClick,
        )
    )

/** "今天 14:32" / "昨天" / "11月14日" —— 列表里看相对时间比看绝对日期快 */
internal fun relativeTime(ts: Long): String {
    if (ts <= 0) return ""
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = ts }
    val sameDay = now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)

    if (sameDay) return SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(ts))

    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    val isYesterday = yesterday.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
        yesterday.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
    if (isYesterday) return "昨天"

    val fmt = if (now.get(Calendar.YEAR) == then.get(Calendar.YEAR)) "M月d日" else "yyyy年M月"
    return SimpleDateFormat(fmt, Locale.CHINA).format(Date(ts))
}
