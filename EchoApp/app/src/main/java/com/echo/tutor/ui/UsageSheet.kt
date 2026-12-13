package com.echo.tutor.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.echo.tutor.data.UsageLogEntity
import com.echo.tutor.session.UsageStats
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * token 与花费面板。
 *
 * 为什么值得单独做个面板：这是用户唯一能自己核对"钱花在哪"的地方。
 * token 数是接口返回的硬数据（usage 字段），金额是按单价算的估算值——
 * 这两者必须分开呈现，否则用户看到对不上的账单会觉得 App 在乱算。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsageSheet(
    stats: UsageStats,
    logs: List<UsageLogEntity>,
    allTime: Boolean,
    onSwitch: (Boolean) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var confirmClear by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.White,
        dragHandle = { BottomSheetDefaults.DragHandle(color = C.Line) },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("token 消耗", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = C.Ink)
                    Text(
                        if (allTime) "开机以来所有会话" else "本次会话",
                        fontSize = 11.5.sp,
                        color = C.Muted
                    )
                }
                SegChip("本次", !allTime) { onSwitch(false) }
                Spacer(Modifier.width(6.dp))
                SegChip("全部", allTime) { onSwitch(true) }
            }

            Spacer(Modifier.height(14.dp))

            // 大数字：总 token
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    fmtCount(stats.total),
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Medium,
                    color = C.Ink,
                    letterSpacing = (-0.5).sp
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "tokens",
                    fontSize = 12.sp,
                    color = C.Muted,
                    modifier = Modifier.padding(bottom = 5.dp)
                )
                Spacer(Modifier.weight(1f))
                Text(
                    String.format("≈ ¥%.4f", stats.cost),
                    fontSize = 14.sp,
                    color = C.InkSoft,
                    modifier = Modifier.padding(bottom = 5.dp)
                )
            }

            Spacer(Modifier.height(12.dp))

            Row(Modifier.fillMaxWidth()) {
                Metric("输入", fmtCount(stats.prompt), Modifier.weight(1f))
                Metric("输出", fmtCount(stats.completion), Modifier.weight(1f))
                Metric(
                    "缓存命中",
                    if (stats.prompt > 0) String.format("%.0f%%", stats.cacheHitRate * 100) else "—",
                    Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth()) {
                Metric("联网搜索", "${stats.search} 次", Modifier.weight(1f))
                Metric("云端语音", "${stats.ttsChars} 字", Modifier.weight(1f))
                Metric("调用", "${stats.calls} 次", Modifier.weight(1f))
            }

            Spacer(Modifier.height(14.dp))

            Text(
                "输入里命中缓存的部分只要 1/50 的价钱，所以「缓存命中」越高越省。" +
                    "金额按设置里的单价估算，token 数是接口返回的原始数据。",
                fontSize = 11.sp,
                lineHeight = 17.sp,
                color = Color(0xFF9A968C)
            )

            if (logs.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = C.Line, thickness = 1.dp)
                Text(
                    "最近调用",
                    fontSize = 11.5.sp,
                    color = C.Muted,
                    modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)
                )
                LazyColumn(Modifier.heightIn(max = 230.dp)) {
                    items(logs, key = { it.id }) { l ->
                        LogRow(l)
                    }
                }
            } else {
                Spacer(Modifier.height(16.dp))
                Text(
                    "还没有调用记录。聊完一轮之后这里会有明细。",
                    fontSize = 12.sp,
                    color = Color(0xFFB4B2A9)
                )
            }

            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "清空统计",
                    fontSize = 12.sp,
                    color = C.Muted,
                    modifier = Modifier
                        .clickable { confirmClear = true }
                        .padding(vertical = 6.dp)
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "只清空统计，不影响聊天记录",
                    fontSize = 10.5.sp,
                    color = Color(0xFFB4B2A9)
                )
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清空统计？", fontSize = 16.sp) },
            text = {
                Text(
                    "所有用量记录会被删除，聊天记录和会话都保留。",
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

@Composable
private fun SegChip(label: String, on: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (on) C.User else Color.White,
        border = BorderStroke(1.dp, if (on) C.User else C.Line)
    ) {
        Text(
            label,
            fontSize = 11.5.sp,
            color = if (on) Color.White else C.Muted,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, fontSize = 10.5.sp, color = C.Muted)
        Spacer(Modifier.height(2.dp))
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = C.InkSoft)
    }
}

@Composable
private fun LogRow(l: UsageLogEntity) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .background(kindColor(l.kind).first, RoundedCornerShape(4.dp))
                .padding(horizontal = 5.dp, vertical = 1.dp)
        ) {
            Text(kindLabel(l.kind), fontSize = 10.sp, color = kindColor(l.kind).second)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            if (l.ttsChars > 0) "${l.ttsChars} 字符" else "${fmtCount(l.promptTokens)} → ${fmtCount(l.completionTokens)}",
            fontSize = 11.5.sp,
            color = C.InkSoft,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            timeOf(l.ts),
            fontSize = 10.5.sp,
            color = Color(0xFFB4B2A9)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            if (l.costCny <= 0) "免费" else String.format("¥%.4f", l.costCny),
            fontSize = 11.sp,
            color = if (l.costCny <= 0) C.Add else C.Muted
        )
    }
}

private fun kindLabel(kind: String): String = when (kind) {
    "opening" -> "开场白"
    "analyze" -> "批改"
    "summarize" -> "记忆压缩"
    "topic" -> "出题"
    "tts" -> "语音"
    else -> kind
}

private fun kindColor(kind: String): Pair<Color, Color> = when (kind) {
    "analyze" -> Color(0xFFE8F5EF) to Color(0xFF1E7A5A)
    "tts" -> Color(0xFFF3EFFA) to Color(0xFF5B4B85)
    "summarize" -> Color(0xFFEAF0FA) to Color(0xFF2A4E7E)
    else -> Color(0xFFF0EFEC) to Color(0xFF8A8780)
}

private fun timeOf(ts: Long): String =
    if (ts <= 0) "" else SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(ts))

/** 1234 -> 1.2k，让顶栏那行小字不至于太长 */
fun fmtCount(n: Int): String = when {
    n >= 1_000_000 -> String.format("%.1fM", n / 1_000_000.0)
    n >= 1000 -> String.format("%.1fk", n / 1000.0)
    else -> n.toString()
}
