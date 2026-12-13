package com.echo.tutor.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.echo.tutor.llm.Msg
import com.echo.tutor.session.Phase
import com.echo.tutor.session.UiState
import kotlinx.coroutines.delay
import kotlin.random.Random

/**
 * v0.9.8 陪伴角色：藏青海豹鸟「小伴」。
 *
 * **零功能**：没有点击层、不吃手势、不发声、不联网。它只活着——
 * 呼吸、眨眼、眼神飘、歪头；你跟读过关它眯眼跳一下，老师说话它侧头看，
 * 一分钟没动静它打盹飘 z z。
 *
 * 为什么不用真 Live2D：旧桌宠的 Cubism Web SDK + c_0120 模型已随桌宠一起删除；
 * 新形象没有 .moc3（本环境产不出），分层纸偶用 Canvas 程序化绘制，
 * 各部件天然对齐，无资产、无授权、离线，观感等同轻量 Live2D。
 */
@Composable
fun Companion(
    s: UiState,
    modifier: Modifier = Modifier,
) {
    val navy = Color(0xFF1F3A5F)
    val navyDark = Color(0xFF16293F)
    val cream = Color(0xFFF6F1E7)
    val blush = Color(0xFFF2A9A0)
    val beak = Color(0xFFE8A15C)
    val ink = Color(0xFF20242A)

    // ---- 呼吸：3.2s 一个起伏，支点在脚底 ----
    val breath by rememberInfiniteTransition(label = "breath").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Reverse),
        label = "breath",
    )
    // ---- 歪头：±3° 慢摆 ----
    val tilt by rememberInfiniteTransition(label = "tilt").animateFloat(
        initialValue = -3f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(tween(3000, easing = LinearEasing), RepeatMode.Reverse),
        label = "tilt",
    )

    // ---- 眨眼：随机间隔，闭 120ms ----
    var blink by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(2400, 5200))
            blink = true
            delay(120)
            blink = false
        }
    }

    // ---- 眼神：说话的人优先，否则随机飘 ----
    var gazeTarget by remember { mutableStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(4000, 7000))
            gazeTarget = Random.nextFloat() * 2f - 1f
        }
    }
    val speaking = when {
        s.liveText.isNotBlank() -> 1f          // 学生在说：看右
        s.replying || s.phase == Phase.TUTOR_SPEAKING || s.phase == Phase.DEMOING -> -1f // 老师在说：看左
        else -> null
    }
    val gaze by animateFloatAsState(
        targetValue = speaking ?: gazeTarget,
        animationSpec = tween(600),
        label = "gaze",
    )

    // ---- 开心：跟读/整句过关的 ✓ 徽章多了一条就跳一下 ----
    val happyTick = s.messages.count { it.type == Msg.Type.BADGE && it.text.startsWith("✓") }
    var happy by remember { mutableStateOf(false) }
    LaunchedEffect(happyTick) {
        if (happyTick > 0) {
            happy = true
            delay(1200)
            happy = false
        }
    }
    val lift by animateFloatAsState(if (happy) 1f else 0f, tween(180), label = "lift")

    // ---- 打盹：任何状态变化都算"有动静"；60s 没动静就睡 ----
    var asleep by remember { mutableStateOf(false) }
    LaunchedEffect(s.messages.size, s.phase, s.listening, s.liveText) {
        asleep = false
        delay(60_000)
        asleep = true
    }
    val zAlpha by rememberInfiniteTransition(label = "z").animateFloat(
        initialValue = 0.25f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Reverse),
        label = "z",
    )

    Box(modifier.size(72.dp)) {
        Canvas(
            Modifier
                .size(72.dp)
                .graphicsLayer {
                    scaleX = 1f + 0.015f * breath
                    scaleY = 1f + 0.02f * breath
                    rotationZ = if (asleep) 0f else tilt
                    translationY = -lift * 10.dp.toPx()
                    transformOrigin = TransformOrigin(0.5f, 1f)
                }
        ) {
            val w = size.width
            val h = size.height

            // 鳍：开心时右边那只举起来挥
            drawOval(navy, Offset(0.02f * w, 0.50f * h), Size(0.17f * w, 0.30f * h))
            rotate(degrees = if (happy) -50f else 0f, pivot = Offset(0.90f * w, 0.52f * h)) {
                drawOval(navy, Offset(0.81f * w, 0.50f * h), Size(0.17f * w, 0.30f * h))
            }

            // 身体 + 肚皮
            drawOval(navy, Offset(0.10f * w, 0.10f * h), Size(0.80f * w, 0.86f * h))
            drawOval(cream, Offset(0.27f * w, 0.46f * h), Size(0.46f * w, 0.44f * h))

            // 呆毛
            val ahoge = Path().apply {
                moveTo(0.50f * w, 0.12f * h)
                quadraticBezierTo(0.52f * w, 0.02f * h, 0.60f * w, 0.04f * h)
            }
            drawPath(ahoge, navy, style = Stroke(width = 0.035f * w, cap = StrokeCap.Round))

            // 眼睛：睁眼=黑圆+高光；闭眼/开心/睡=∩ 弧
            val closed = blink || happy || asleep
            val ex = gaze * 0.02f * w
            for (cx in listOf(0.36f, 0.64f)) {
                val c = Offset(cx * w + ex, 0.34f * h)
                if (closed) {
                    drawArc(
                        color = ink,
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = Offset(c.x - 0.07f * w, c.y - 0.05f * w),
                        size = Size(0.14f * w, 0.10f * w),
                        style = Stroke(width = 0.028f * w, cap = StrokeCap.Round),
                    )
                } else {
                    drawCircle(ink, 0.075f * w, c)
                    drawCircle(Color.White, 0.026f * w, Offset(c.x - 0.02f * w, c.y - 0.025f * w))
                }
            }

            // 腮红
            drawOval(blush, Offset(0.19f * w, 0.44f * h), Size(0.13f * w, 0.075f * h))
            drawOval(blush, Offset(0.68f * w, 0.44f * h), Size(0.13f * w, 0.075f * h))

            // 喙
            val beakPath = Path().apply {
                moveTo(0.46f * w, 0.42f * h)
                lineTo(0.54f * w, 0.42f * h)
                lineTo(0.50f * w, 0.48f * h)
                close()
            }
            drawPath(beakPath, beak)

            // 开心时张嘴笑
            if (happy) {
                drawArc(
                    color = navyDark,
                    startAngle = 0f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(0.44f * w, 0.50f * h),
                    size = Size(0.12f * w, 0.08f * h),
                )
            }
        }

        if (asleep) {
            Text(
                "z z",
                fontSize = 11.sp,
                color = navy.copy(alpha = zAlpha),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 6.dp, y = (-4).dp)
            )
        }
    }
}
