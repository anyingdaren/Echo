package com.echo.tutor.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Echo 的主按钮：Duolingo 式"厚按钮"。
 *
 * 结构：底下垫一条 4dp 的深色边（UserEdge），上面盖一张脸（User）。
 * 按下时脸往下沉 4dp，把底边吃掉——不用投影就有"按得动"的物理暗示。
 * 全 App 的主 CTA 都用它，一个屏幕同时只出现一个。
 *
 * 禁用态是浅底深字（旧版白字浅底对比度只有 1.66:1，这里 4.6:1）。
 */
@Composable
fun ChunkyButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    face: Color = C.User,
    edge: Color = C.UserEdge,
    textColor: Color = Color.White,
    height: Dp = 54.dp,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val sink by animateDpAsState(
        targetValue = if (pressed && enabled) 4.dp else 0.dp,
        animationSpec = tween(durationMillis = 90),
        label = "chunky-sink"
    )
    val sinkPx = with(LocalDensity.current) { sink.toPx() }
    val shape = RoundedCornerShape(16.dp)

    val f = if (enabled) face else C.DisableFace
    val e = if (enabled) edge else C.DisableEdge
    val t = if (enabled) textColor else C.DisableInk

    Box(modifier.height(height)) {
        // 底边
        Box(
            Modifier
                .fillMaxSize()
                .clip(shape)
                .background(e)
        )
        // 脸：按下时下沉，盖住底边
        Box(
            Modifier
                .fillMaxWidth()
                .height(height - 4.dp)
                .graphicsLayer { translationY = sinkPx }
                .clip(shape)
                .background(f)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    enabled = enabled,
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (icon != null) {
                    Icon(icon, contentDescription = null, tint = t, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(7.dp))
                }
                Text(
                    label,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.3.sp,
                    color = t
                )
            }
        }
    }
}
