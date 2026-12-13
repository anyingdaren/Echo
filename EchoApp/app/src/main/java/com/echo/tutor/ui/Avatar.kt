package com.echo.tutor.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File

/**
 * 头像存储。
 *
 * v0.7 之后头像按**槽位**存，不再只有"老师/我"两个：
 * - `student`                  我自己
 * - `teacher<id>`              某位老师
 *
 * 默认图在 assets 里（`avatars/<avatarKey>.png`），用户换过就用 filesDir 里的那张，
 * 压到 512×512 PNG，**不上传**。用 [version] 做变更通知：换完自增一次，
 * 所有读头像的界面自动重组。
 */
object AvatarStore {

    const val STUDENT = "student"

    /** 老师的槽位名。id 变了就是另一个人，头像不该跟着串 */
    fun slotForTeacher(id: Long): String = "teacher$id"

    /** 换头像后自增，读到它的 composable 会重组 */
    var version by mutableStateOf(0)
        private set

    private fun fileOf(ctx: Context, slot: String) = File(ctx.filesDir, "avatar_$slot.png")

    fun hasCustom(ctx: Context, slot: String): Boolean = fileOf(ctx, slot).exists()

    fun load(ctx: Context, slot: String, assetKey: String): ImageBitmap? {
        val custom = fileOf(ctx, slot)
        val bmp = if (custom.exists()) {
            runCatching { BitmapFactory.decodeFile(custom.absolutePath) }.getOrNull()
        } else {
            runCatching {
                ctx.assets.open("avatars/$assetKey.png").use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
        }
        return bmp?.asImageBitmap()
    }

    /** 用户选了新图：压到 512 并存盘。返回是否成功 */
    fun save(ctx: Context, slot: String, uri: Uri): Boolean = runCatching {
        val src = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            ?: return false
        val side = minOf(src.width, src.height)
        // 先按短边居中裁成正方形，否则宽图会把人脸压扁
        val square = android.graphics.Bitmap.createBitmap(
            src,
            (src.width - side) / 2,
            (src.height - side) / 2,
            side,
            side
        )
        val out = android.graphics.Bitmap.createScaledBitmap(square, 512, 512, true)
        fileOf(ctx, slot).outputStream().use {
            out.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        if (src !== square) square.recycle()
        version++
        true
    }.getOrDefault(false)

    fun reset(ctx: Context, slot: String) {
        fileOf(ctx, slot).delete()
        version++
    }
}

/** 圆形头像。没有自定义图就用 assets 里的默认插画，再没有就退成一个字母 */
@Composable
fun Avatar(slot: String, assetKey: String, size: Dp = 34.dp, initial: String = "") {
    val ctx = LocalContext.current
    // 读 version，头像一换这里就重新解码
    val v = AvatarStore.version
    val bmp = remember(v, slot, assetKey) { AvatarStore.load(ctx, slot, assetKey) }

    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(C.EchoBg)
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    initial.ifBlank { assetKey.take(1).uppercase() },
                    color = C.Muted,
                    fontSize = (size.value * 0.38f).sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

/** 某位老师的头像 */
@Composable
fun TeacherAvatar(teacherId: Long, avatarKey: String, name: String, size: Dp = 34.dp) {
    Avatar(
        slot = AvatarStore.slotForTeacher(teacherId),
        assetKey = avatarKey,
        size = size,
        initial = name.take(1).uppercase(),
    )
}

/** 我自己的头像 */
@Composable
fun StudentAvatar(size: Dp = 34.dp) {
    Avatar(slot = AvatarStore.STUDENT, assetKey = "student", size = size, initial = "我")
}

/**
 * 微信式气泡：头像在左/右，气泡带一个指向头像的小三角。
 *
 * 三角用 Canvas 画而不是图片：气泡背景色是会被主题改的，画出来永远同色。
 * 三角贴在气泡顶部偏下一点，和微信一样。
 */
@Composable
fun BubbleRow(
    mine: Boolean,
    maxWidth: Dp,
    color: Color,
    borderColor: Color? = null,
    showAvatar: Boolean = true,
    teacherId: Long = 0,
    teacherAvatarKey: String = "mike",
    teacherName: String = "",
    /** 点老师头像。v0.8.3 起头像就是换头像的入口，气泡和顶栏都算 */
    onAvatarClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = if (mine) {
        RoundedCornerShape(16.dp, 16.dp, 5.dp, 16.dp)
    } else {
        RoundedCornerShape(16.dp, 16.dp, 16.dp, 5.dp)
    }

    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        if (!mine) {
            Box(Modifier.width(34.dp)) {
                if (showAvatar) {
                    Box(
                        Modifier.then(
                            if (onAvatarClick != null) Modifier.clickable { onAvatarClick() }
                            else Modifier
                        )
                    ) {
                        TeacherAvatar(teacherId, teacherAvatarKey, teacherName, 34.dp)
                    }
                }
            }
            Spacer(Modifier.width(6.dp))
            Tail(color, pointingLeft = true)
        }

        androidx.compose.material3.Surface(
            shape = shape,
            color = color,
            border = borderColor?.let { BorderStroke(1.dp, it) },
            modifier = Modifier.widthIn(max = maxWidth)
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) { content() }
        }

        if (mine) {
            Tail(color, pointingLeft = false)
            Spacer(Modifier.width(6.dp))
            Box(Modifier.width(34.dp)) {
                if (showAvatar) StudentAvatar(34.dp)
            }
        }
    }
}

/** 6×12 的小三角，一块纯色贴上去 */
@Composable
private fun Tail(color: Color, pointingLeft: Boolean) {
    Canvas(
        Modifier
            .padding(top = 11.dp)
            .size(6.dp, 12.dp)
    ) {
        val p = Path().apply {
            if (pointingLeft) {
                moveTo(size.width, 0f)
                lineTo(0f, size.height / 2f)
                lineTo(size.width, size.height)
            } else {
                moveTo(0f, 0f)
                lineTo(size.width, size.height / 2f)
                lineTo(0f, size.height)
            }
            close()
        }
        drawPath(p, color)
    }
}

/**
 * 换头像的确认单。v0.8.3 起换头像不再放在设置页：
 * 我自己的在首页右上角，老师的在这位老师的对话里点头像。
 *
 * 用弹窗而不是直接拉相册：一张头像万一点错了，用户没有撤销的手段，
 * 给他一个"更换 / 恢复默认 / 取消"的选择更稳。
 */
@Composable
fun AvatarSheet(
    who: String,
    onPick: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${who}的头像", fontSize = 16.sp, fontWeight = FontWeight.Medium) },
        text = {
            Column {
                Text(
                    "换一张？只存在这台手机上，不会上传。",
                    fontSize = 12.5.sp,
                    lineHeight = 19.sp,
                    color = C.Muted
                )
                Spacer(Modifier.height(14.dp))
                SheetAction("从相册选一张", C.User) { onPick() }
                Spacer(Modifier.height(4.dp))
                SheetAction("恢复默认头像", C.Muted) { onReset() }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("取消", fontSize = 13.5.sp, color = C.Muted) }
        },
        containerColor = C.Card,
    )
}

@Composable
private fun SheetAction(label: String, color: Color, onClick: () -> Unit) {
    Text(
        label,
        fontSize = 14.sp,
        color = color,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 10.dp)
    )
}
