package com.echo.tutor.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.echo.tutor.data.PracticeRow
import com.echo.tutor.memory.ErrorPattern
import com.echo.tutor.session.ProfileView
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * 学习档案。
 *
 * **这一页是综合视角**：老师各记各的（换老师真的换了个人），但"我这段时间到底练得怎么样"
 * 必须合起来看。所以这里的数据是跨老师汇总的，标题也只写"累计/连续/练过多少天"，
 * 不再挂某一位老师的名字。
 *
 * 三层信息，从"大概"到"具体"：
 * 1. 热力图 —— 哪天练了、练了多少（GitHub 贡献图那套）
 * 2. 常犯错误 —— 现在还在犯什么（聚合所有老师的记录）
 * 3. 练习记录 —— 按天分组的每一条批改，能一路翻回去看当时改了什么
 */
@Composable
fun ProfileScreen(
    view: ProfileView,
    onBack: () -> Unit,
    onMerge: ((Boolean) -> Unit) -> Unit,
    onClear: () -> Unit,
) {
    var merging by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    val patterns = view.patterns.filter { it.count > 0 }
    val dayMap = remember(view.dayCounts) { view.dayCounts.associate { it.day to it.n } }
    val groups = remember(view.logs) { view.logs.groupBy { it.day }.toList() }

    Column(
        Modifier
            .fillMaxSize()
            .background(C.Bg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(40.dp)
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
            Text("学习档案", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = C.Ink)
        }
        HorizontalDivider(color = C.Line, thickness = 0.5.dp)

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 30.dp)
        ) {
            item { HeatCard(view, dayMap) }

            item { SectionTitle("常犯错误", "所有老师加起来，你还欠着的表达习惯") }
            item {
                if (patterns.isEmpty()) {
                    EmptyCard(
                        "还没有足够的记录",
                        "聊几轮之后这里会出现你的高频错误——同一个毛病犯上两次，" +
                            "老师下次批改就会专门盯着它。"
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color.White,
                        border = BorderStroke(1.dp, C.Line),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(vertical = 4.dp)) {
                            patterns.take(10).forEachIndexed { i, p ->
                                if (i > 0) {
                                    HorizontalDivider(
                                        color = Color(0xFFF4F2EE),
                                        thickness = 1.dp,
                                        modifier = Modifier.padding(horizontal = 14.dp)
                                    )
                                }
                                PatternRow(p)
                            }
                            if (patterns.size > 10) {
                                Text(
                                    "还有 ${patterns.size - 10} 项，只显示最常犯的 10 个",
                                    fontSize = 11.sp,
                                    color = C.Faint,
                                    modifier = Modifier.padding(
                                        start = 14.dp, end = 14.dp, top = 10.dp, bottom = 10.dp
                                    )
                                )
                            }
                        }
                    }
                }
            }

            if (view.mastered.isNotEmpty()) {
                item { SectionTitle("已经改掉的", null) }
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color.White,
                        border = BorderStroke(1.dp, C.Line),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            view.mastered.take(12).forEach { m ->
                                Row(
                                    Modifier.padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        Modifier
                                            .size(5.dp)
                                            .background(C.Add, CircleShape)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(m, fontSize = 12.5.sp, color = C.InkSoft)
                                }
                            }
                        }
                    }
                }
            }

            item {
                SectionTitle(
                    "练习记录",
                    if (view.logs.isEmpty()) null else "按天倒序，只列改过的句子"
                )
            }

            if (view.logs.isEmpty()) {
                item {
                    EmptyCard(
                        "还没有练习记录",
                        "每次老师说「这句可以更自然」都会记在这里，按天分组。" +
                            "换话题不会丢，换老师也不会丢。"
                    )
                }
            } else {
                groups.forEach { (day, rows) ->
                    item(key = "d-$day") { DayHeader(day, dayMap[day] ?: rows.size) }
                    // 不给 key：同一秒里两条相同原句会撞 key，LazyColumn 会直接崩
                    items(rows) { row -> LogRow(row) }
                }
            }

            item {
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            if (!merging) {
                                merging = true
                                note = null
                                onMerge { ok ->
                                    merging = false
                                    note = if (ok) "标签已整理好" else "暂时没有需要整理的新错误"
                                }
                            }
                        },
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, C.Line)
                    ) {
                        Text(
                            if (merging) "正在整理…" else "整理标签",
                            fontSize = 12.5.sp,
                            color = C.User
                        )
                    }
                    OutlinedButton(
                        onClick = { confirmClear = true },
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, C.Line)
                    ) {
                        Text("清空档案", fontSize = 12.5.sp, color = C.Del)
                    }
                }
                note?.let {
                    Text(
                        it,
                        fontSize = 11.5.sp,
                        color = C.Muted,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "「整理标签」会把零散的改法归并成一句人话（例如把十几种 -s 漏写归为" +
                        "「第三人称单数漏 -s」），一次约 0.001 元。热力图和记录都是本地统计，不花钱。",
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                    color = C.Faint
                )
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清空学习档案？", fontSize = 16.sp) },
            text = {
                Text(
                    "所有老师记着的常犯错误和已改正记录都会被删除。聊天记录不受影响，" +
                        "但每位老师都会重新从「不认识你」开始。",
                    fontSize = 13.sp,
                    lineHeight = 20.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmClear = false; onClear() }) {
                    Text("清空", color = C.Del)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("取消", color = C.Muted) }
            },
        )
    }
}

// ---------------- 顶部：热力图 + 统计 ----------------

/**
 * 热力图 + 三个数字 + 每位老师的贡献。
 *
 * 格子按"那天我说了几句英文"上色，不是"聊了几轮"——老师话多话少是他的事，
 * 这一格该如实反映我练了多少。
 */
@Composable
private fun HeatCard(view: ProfileView, dayMap: Map<String, Int>) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        border = BorderStroke(1.dp, C.Line),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    "${view.totalRounds}",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Medium,
                    color = C.Ink,
                    letterSpacing = (-0.5).sp
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "句说出口的英文",
                    fontSize = 12.5.sp,
                    color = C.Muted,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            Spacer(Modifier.height(14.dp))

            Heatmap(dayMap)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("最近 12 周", fontSize = 10.sp, color = C.Faint)
                Spacer(Modifier.weight(1f))
                Text("少", fontSize = 10.sp, color = C.Faint)
                Spacer(Modifier.width(4.dp))
                LEVELS.forEach { c ->
                    Box(
                        Modifier
                            .padding(horizontal = 1.dp)
                            .size(9.dp)
                            .background(c, RoundedCornerShape(2.dp))
                    )
                }
                Spacer(Modifier.width(4.dp))
                Text("多", fontSize = 10.sp, color = C.Faint)
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = Color(0xFFF4F2EE), thickness = 1.dp)
            Spacer(Modifier.height(12.dp))

            Row(Modifier.fillMaxWidth()) {
                Stat("累计练习", "${view.totalSessions} 个话题", Modifier.weight(1f))
                Stat("连续", "${view.streak} 天", Modifier.weight(1f), "最长 ${view.bestStreak} 天")
                Stat("练过", "${view.activeDays} 天", Modifier.weight(1f))
            }

            if (view.teachers.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    view.teachers.take(4).forEach { t ->
                        Row(
                            Modifier
                                .background(Color(0xFFF7F5F1), RoundedCornerShape(10.dp))
                                .padding(start = 4.dp, end = 8.dp, top = 3.dp, bottom = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TeacherAvatar(t.teacherId, t.avatarKey, t.name, 16.dp)
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "${t.name} ${t.rounds}",
                                fontSize = 10.5.sp,
                                color = C.Muted,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 12 周 × 7 天。列是周，行是周一到周日 */
@Composable
private fun Heatmap(dayMap: Map<String, Int>) {
    val today = LocalDate.now()
    // 对齐到"本周周一往前推 11 周"，这样每一列都是完整的周一到周日
    val firstMonday = today
        .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        .minusWeeks(11)

    val columns = (0 until 12).map { w ->
        (0 until 7).map { d ->
            val date = firstMonday.plusWeeks(w.toLong()).plusDays(d.toLong())
            date to if (date.isAfter(today)) null else (dayMap[date.toString()] ?: 0)
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        columns.forEach { week ->
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                week.forEach { (_, n) ->
                    Box(
                        Modifier
                            .size(14.dp)
                            .background(
                                // 未来那几天留空，不然看着像"全是 0"
                                if (n == null) Color.Transparent else levelColor(n),
                                RoundedCornerShape(2.5.dp)
                            )
                    )
                }
            }
        }
    }
}

private val LEVELS = listOf(
    Color(0xFFEDEBE6),
    Color(0xFFCFE3CB),
    Color(0xFF9AC79A),
    Color(0xFF5AA46C),
    Color(0xFF2C6E45),
)

/** 一天说 1 句就算"练了"，所以 0 和 1 之间必须有一个明显的颜色差 */
private fun levelColor(n: Int): Color = when {
    n <= 0 -> LEVELS[0]
    n <= 2 -> LEVELS[1]
    n <= 5 -> LEVELS[2]
    n <= 10 -> LEVELS[3]
    else -> LEVELS[4]
}

@Composable
private fun Stat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    sub: String? = null,
) {
    Column(modifier) {
        Text(label, fontSize = 10.5.sp, color = C.Muted)
        Spacer(Modifier.height(2.dp))
        Text(value, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = C.InkSoft)
        if (sub != null) {
            Text(sub, fontSize = 9.5.sp, color = C.Faint)
        }
    }
}

// ---------------- 常犯错误 ----------------

@Composable
private fun PatternRow(p: ErrorPattern) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                p.label.ifBlank { prettyKey(p.key) },
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = C.Ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            // 已经有标签了就把原始 from→to 降成小字，否则信息丢了
            if (p.label.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    prettyKey(p.key),
                    fontSize = 11.sp,
                    color = C.Faint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            p.samples.firstOrNull()?.let { s ->
                Spacer(Modifier.height(4.dp))
                Text(
                    "「$s」",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = Color(0xFFB4B2A9),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Box(
                Modifier
                    .background(C.WarnBg, RoundedCornerShape(9.dp))
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    "×${p.count}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = C.WarnInk
                )
            }
            if (p.lastSeen > 0) {
                Spacer(Modifier.height(4.dp))
                Text(dayOf(p.lastSeen), fontSize = 10.sp, color = C.Faint)
            }
        }
    }
}

// ---------------- 练习记录 ----------------

@Composable
private fun DayHeader(day: String, rounds: Int) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            dayLabel(day),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = C.InkSoft
        )
        Spacer(Modifier.width(6.dp))
        Text("$rounds 轮", fontSize = 10.5.sp, color = C.Faint)
        Spacer(Modifier.width(10.dp))
        HorizontalDivider(color = C.Line, thickness = 0.5.dp, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun LogRow(row: PracticeRow) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.Top
    ) {
        TeacherAvatar(row.teacherId, row.teacherAvatarKey, row.teacherName, 18.dp)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(row.teacherName, fontSize = 10.5.sp, color = C.Muted)
                Spacer(Modifier.width(5.dp))
                Text(
                    row.sessionTitle.ifBlank { "—" }.take(14),
                    fontSize = 10.5.sp,
                    color = C.Faint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.weight(1f))
                Text(
                    // 不用 LocalTime.ofInstant：那是 Java 9 的 API，Android 上部分机型会
                    // 在运行时抛 NoSuchMethodError（编译期能过，装上去才炸）
                    runCatching {
                        val t = java.time.Instant.ofEpochMilli(row.ts)
                            .atZone(java.time.ZoneId.systemDefault())
                        "%02d:%02d".format(t.hour, t.minute)
                    }.getOrDefault(""),
                    fontSize = 10.sp,
                    color = C.Faint
                )
            }
            Spacer(Modifier.height(3.dp))
            Text(
                row.original,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = C.Muted,
                textDecoration = TextDecoration.LineThrough,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(1.dp))
            Text(
                row.corrected,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                color = C.Ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (row.reason.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    row.reason,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = C.Faint,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// ---------------- 小件 ----------------

@Composable
private fun SectionTitle(title: String, sub: String?) {
    Column(Modifier.padding(top = 18.dp, bottom = 8.dp)) {
        Text(title, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = C.Muted)
        if (sub != null) {
            Spacer(Modifier.height(2.dp))
            Text(sub, fontSize = 10.5.sp, color = C.Faint)
        }
    }
}

@Composable
private fun EmptyCard(title: String, body: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        border = BorderStroke(1.dp, C.Line),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, fontSize = 13.5.sp, color = C.Ink)
            Spacer(Modifier.height(6.dp))
            Text(body, fontSize = 12.sp, lineHeight = 19.sp, color = C.Muted)
        }
    }
}

private fun prettyKey(key: String): String =
    key.replace(" -> ", " → ").replace("->", "→")

/** "今天" / "昨天" / "11月20日 周四" / "2025年11月" */
private fun dayLabel(day: String): String {
    val d = runCatching { LocalDate.parse(day) }.getOrNull() ?: return day
    val today = LocalDate.now()
    val week = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
    return when {
        d == today -> "今天"
        d == today.minusDays(1) -> "昨天"
        d.year == today.year ->
            "${d.monthValue}月${d.dayOfMonth}日 ${week[d.dayOfWeek.value - 1]}"
        else -> "${d.year}年${d.monthValue}月"
    }
}

private fun dayOf(ts: Long): String {
    val d = java.time.Instant.ofEpochMilli(ts)
        .atZone(java.time.ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    return when {
        d == today -> "今天"
        d == today.minusDays(1) -> "昨天"
        d.year == today.year -> "${d.monthValue}月${d.dayOfMonth}日"
        else -> "${d.year}年${d.monthValue}月"
    }
}
