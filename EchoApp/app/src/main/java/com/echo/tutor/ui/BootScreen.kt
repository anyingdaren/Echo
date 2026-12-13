package com.echo.tutor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.echo.tutor.core.Settings
import com.echo.tutor.session.Boot
import com.echo.tutor.session.UiState

@Composable
fun BootScreen(
    s: UiState,
    onSave: (Settings) -> Unit,
    onRetry: () -> Unit,
    onSkipKey: () -> Unit = {},
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(C.Bg)
            // 让开状态栏 / 导航栏 / 刘海；这里包含输入法，否则键盘会盖住"开始第一次对话"
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        when (s.boot) {
            Boot.EXTRACTING, Boot.LOADING -> Preparing(s)
            Boot.NEED_MODELS -> Message(
                title = "安装包里没有模型",
                body = "请按 README 把 SenseVoice 和 Piper 放进 assets/models/ 后重新打包。",
                action = "重试",
                onAction = onRetry
            )
            Boot.ERROR -> Message(
                title = "启动失败",
                body = s.error ?: "未知错误",
                action = "重试",
                onAction = onRetry
            )
            Boot.NEED_KEY -> ApiForm(s.settings, onSave, onSkipKey)
            else -> Box {}
        }
    }
}

@Composable
private fun Preparing(s: UiState) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Echo", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = C.Ink)
        Spacer(Modifier.height(28.dp))
        if (s.boot == Boot.EXTRACTING) {
            LinearProgressIndicator(
                progress = { s.percent / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = C.User,
                trackColor = C.Line,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                "正在准备语音模型 ${s.percent}%",
                fontSize = 15.sp,
                color = C.Ink,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "只需一次，约 30 秒。之后就永久离线可用。",
                fontSize = 13.sp,
                color = C.Muted
            )
            if (s.label.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    s.label,
                    fontSize = 11.sp,
                    color = C.Muted,
                    maxLines = 1
                )
            }
        } else {
            CircularProgressIndicator(color = C.User, strokeWidth = 3.dp)
            Spacer(Modifier.height(14.dp))
            Text(s.label.ifBlank { "正在加载语音模型…" }, fontSize = 14.sp, color = C.Muted)
        }
    }
}

@Composable
private fun Message(title: String, body: String, action: String, onAction: () -> Unit) {
    Column {
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = C.Ink)
        Spacer(Modifier.height(10.dp))
        Text(body, fontSize = 14.sp, color = C.Muted, lineHeight = 21.sp)
        Spacer(Modifier.height(24.dp))
        ChunkyButton(label = action, onClick = onAction, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun ApiForm(current: Settings, onSave: (Settings) -> Unit, onSkip: () -> Unit) {
    var base by remember { mutableStateOf(current.apiBase) }
    var key by remember { mutableStateOf(current.apiKey) }
    var model by remember { mutableStateOf(current.model) }
    var strict by remember { mutableIntStateOf(current.strictness) }

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
    ) {
        Text("先填一下接口", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = C.Ink)
        Spacer(Modifier.height(8.dp))
        Text(
            "语音识别和朗读都在你手机上跑，只有「讲解」这一步需要联网。\nKey 只存在本机。",
            fontSize = 14.sp,
            color = C.Muted,
            lineHeight = 21.sp
        )
        Spacer(Modifier.height(22.dp))

        Field("接口地址", base, "https://api.deepseek.com/v1") { base = it }
        Spacer(Modifier.height(14.dp))
        Field("API Key", key, "sk-...", password = true) { key = it }
        Spacer(Modifier.height(14.dp))
        Field("模型名", model, "deepseek-chat") { model = it }

        Spacer(Modifier.height(20.dp))
        Text("严格度", fontSize = 13.sp, color = C.Ink, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Option("宽松 · 只改会误解的", strict == 0) { strict = 0 }
            Option("标准", strict == 1) { strict = 1 }
        }

        Spacer(Modifier.height(26.dp))
        ChunkyButton(
            label = "开始第一次对话",
            onClick = {
                onSave(current.copy(apiBase = base.trim(), apiKey = key.trim(), model = model.trim(), strictness = strict))
            },
            enabled = key.isNotBlank() && base.isNotBlank() && model.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "支持任何 OpenAI 兼容接口：DeepSeek、豆包方舟、自建网关。",
            fontSize = 12.sp,
            color = C.Muted
        )

        // 第一周验识别质量用的入口：不花钱，只看「说的 → 认出来的」
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable { onSkip() },
            contentAlignment = Alignment.Center
        ) {
            Text(
                "先不填，只测语音识别",
                fontSize = 13.sp,
                color = C.Muted,
                textDecoration = TextDecoration.Underline
            )
        }
    }
}

@Composable
private fun Field(label: String, value: String, hint: String, password: Boolean = false, onChange: (String) -> Unit) {
    Column {
        Text(label, fontSize = 12.5.sp, color = C.Muted)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            placeholder = { Text(hint, color = C.Muted.copy(alpha = 0.7f), fontSize = 14.sp) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (password) KeyboardType.Password else KeyboardType.Uri,
                imeAction = ImeAction.Next
            ),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = C.User,
                unfocusedBorderColor = C.Line,
                focusedContainerColor = Color.White,
                unfocusedContainerColor = Color.White,
            )
        )
    }
}

/** Duolingo 式选项卡：选中 = 浅染底 + 主色描边 + 主色粗字，未选 = 白底发丝线。
 *  选中态靠"颜色 + 描边 + 字重"三件事一起说，不再只靠深浅 */
@Composable
private fun Option(text: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) C.UserSoft else Color.White,
        border = androidx.compose.foundation.BorderStroke(
            if (selected) 2.dp else 1.dp,
            if (selected) C.User else C.Line
        ),
        modifier = Modifier.height(48.dp)
    ) {
        Box(Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
            Text(
                text,
                fontSize = 14.sp,
                color = if (selected) C.User else C.InkSoft,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}
