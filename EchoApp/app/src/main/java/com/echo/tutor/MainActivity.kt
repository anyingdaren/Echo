package com.echo.tutor

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.echo.tutor.data.UsageLogEntity
import com.echo.tutor.session.Boot
import com.echo.tutor.session.ProfileView
import com.echo.tutor.session.SessionEngine
import com.echo.tutor.session.UiState
import com.echo.tutor.session.UsageStats
import com.echo.tutor.ui.AddTeacherScreen
import com.echo.tutor.ui.AvatarStore
import com.echo.tutor.ui.BootScreen
import com.echo.tutor.ui.ChatScreen
import com.echo.tutor.ui.EchoTheme
import com.echo.tutor.ui.HomeScreen
import com.echo.tutor.ui.ProfileScreen
import com.echo.tutor.ui.SettingsScreen
import com.echo.tutor.ui.UsageSheet

/**
 * 页面导航手写，不引 Navigation Compose：少一个依赖，省 300 KB。
 *
 * v0.7 的结构是**一个根 + 四个二级页**：首页（会话列表）是根，聊天、加老师、
 * 设置、学习档案都从它出发、都回到它。没有侧边栏，也没有底部 tab——
 * 这个 App 只有一件事要做（开口说话），多一层导航就多一层干扰。
 */
private sealed interface Screen {
    data object Home : Screen
    data object Chat : Screen
    data object AddTeacher : Screen
    data object Settings : Screen
    data object Profile : Screen
}

class MainActivity : ComponentActivity() {

    private var micGranted by mutableStateOf(false)

    private val askMic = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> micGranted = granted }

    override fun onCreate(savedInstanceState: Bundle?) {
        // 必须写在 super.onCreate 之前。浅色底 + 深色图标。
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        micGranted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        setContent {
            EchoTheme {
                val vm: SessionEngine = viewModel()
                val s by vm.state.collectAsState()
                val sessions by vm.sessions.collectAsState()
                val teachers by vm.teachers.collectAsState()

                var screen by remember { mutableStateOf<Screen>(Screen.Home) }

                var showUsage by remember { mutableStateOf(false) }

                var sheetAll by remember { mutableStateOf(false) }
                var sheetUsage by remember { mutableStateOf(UsageStats()) }
                var sheetLogs by remember { mutableStateOf<List<UsageLogEntity>>(emptyList()) }

                var profile by remember { mutableStateOf(ProfileView()) }
                var cacheBytes by remember { mutableLongStateOf(0L) }
                val voices = remember { vm.voiceOptions() }

                val ctx = LocalContext.current

                // ---------- 换头像：点谁的脸换谁 ----------
                // v0.8.3 起入口只有两个：首页右上角"我"、聊天页老师的头像
                var pickSlot by remember { mutableStateOf<String?>(null) }
                val pickImage = androidx.activity.compose.rememberLauncherForActivityResult(
                    ActivityResultContracts.GetContent()
                ) { uri ->
                    val slot = pickSlot
                    if (uri != null && slot != null) {
                        AvatarStore.save(ctx, slot, uri)
                    }
                    pickSlot = null
                }
                fun pickAvatar(slot: String) {
                    pickSlot = slot
                    pickImage.launch("image/*")
                }

                // 第一次进来：播预设老师 + 建那条"教你怎么用"的会话。
                // 放在 NEED_KEY 也跑，是因为没填 Key 的人同样应该看到首页和教程。
                LaunchedEffect(s.boot) {
                    if (s.boot == Boot.READY || s.boot == Boot.NEED_KEY) vm.ensureFirstRun()
                }

                LaunchedEffect(showUsage, sheetAll, s.messages.size) {
                    if (showUsage) {
                        vm.usageStats(sheetAll) { sheetUsage = it }
                        vm.usageLogs(sheetAll, 40) { sheetLogs = it }
                    }
                }

                LaunchedEffect(screen) {
                    when (screen) {
                        is Screen.Profile -> vm.profileView { profile = it }
                        is Screen.Settings -> cacheBytes = vm.ttsCacheBytes()
                        else -> {}
                    }
                }

                // 二级页一律退回首页。聊天页降级成二级页之后，
                // 返回键的语义从"收起抽屉"变成了真正的"离开这段对话"。
                fun backHome() {
                    if (screen is Screen.Chat) vm.leaveChat()
                    screen = Screen.Home
                }

                BackHandler(enabled = screen != Screen.Home) { backHome() }

                Box(Modifier.fillMaxSize()) {
                    // NEED_KEY 仍然先走引导页：第一次进来不填 Key，用户会以为"批改"坏了。
                    // 但预设老师和教程会话已经在这之前播好了（见上面的 LaunchedEffect），
                    // 所以他填完/跳过之后落到的首页是完整的，不会空一下。
                    if (s.boot == Boot.READY) {
                        AnimatedContent(
                            targetState = screen,
                            transitionSpec = {
                                if (targetState is Screen.Home) {
                                    // 返回：二级页向右退出，首页从左侧轻微推入
                                    (slideInHorizontally { -it / 5 } + fadeIn()) togetherWith
                                        (slideOutHorizontally { it } + fadeOut())
                                } else {
                                    (slideInHorizontally { it } + fadeIn()) togetherWith
                                        (slideOutHorizontally { -it / 5 } + fadeOut())
                                }
                            },
                            label = "screen",
                        ) { target ->
                            when (target) {
                                is Screen.Home -> HomeScreen(
                                    sessions = sessions,
                                    teachers = teachers,
                                    onOpen = { id ->
                                        vm.openSession(id)
                                        screen = Screen.Chat
                                    },
                                    onAddTeacher = { screen = Screen.AddTeacher },
                                    onDeleteSession = { id -> vm.deleteSession(id) },
                                    onExportSession = { id ->
                                        vm.exportSession(id) { md -> share("Echo 会话", md) }
                                    },
                                    onProfile = { screen = Screen.Profile },
                                    onSettings = { screen = Screen.Settings },
                                    onUsage = { showUsage = true },
                                    onPickMyAvatar = { pickAvatar(AvatarStore.STUDENT) },
                                )

                                is Screen.AddTeacher -> AddTeacherScreen(
                                    teachers = teachers,
                                    voiceOptions = voices,
                                    readyVoices = s.readyVoices,
                                    downloadPct = s.downloadPct,
                                    usable = s.settings.usable,
                                    webEnabled = s.settings.webSearchEnabled,
                                    busyTopic = s.busyTopic,
                                    onBack = { screen = Screen.Home },
                                    onOpenSettings = { screen = Screen.Settings },
                                    onDownloadVoice = { vm.downloadVoice(it) },
                                    onLoadTopics = { cat, cb -> vm.loadTopics(cat) { cb(it) } },
                                    onSearchNews = { q, cb -> vm.fetchNews(q) { cb(it) } },
                                    onDigestNews = { t, cb -> vm.digestNews(t) { r, e -> cb(r, e) } },
                                    onBuildCustom = { q, cb -> vm.buildCustomTopic(q) { r, e -> cb(r, e) } },
                                    onStartExisting = { teacherId, topic ->
                                        vm.startWith(teacherId, topic)
                                        screen = Screen.Chat
                                    },
                                    onStartNew = { name, voiceId, speed, strictness, topic ->
                                        vm.createTeacher(name, voiceId, speed, strictness, "custom") { id ->
                                            vm.startWith(id, topic)
                                            screen = Screen.Chat
                                        }
                                    },
                                )

                                is Screen.Settings -> SettingsScreen(
                                    s = s,
                                    voices = voices,
                                    cacheBytes = cacheBytes,
                                    onBack = { backHome() },
                                    onSave = { vm.saveSettings(it) },
                                    onTest = { cb -> vm.testConnection(cb) },
                                    onDownloadVoice = { vm.downloadVoice(it) },
                                    onDeleteVoice = { vm.deleteVoice(it) },
                                    onPreview = { text, cb -> vm.previewVoice(text, cb) },
                                    onExportContext = { cb -> vm.exportContext(cb) },
                                    onUsage = { cb -> vm.usageStats(true) { cb(it) } },
                                    onClearUsage = { vm.clearUsage() },
                                    onClearAll = {
                                        vm.clearAllSessions()
                                        screen = Screen.Home
                                    },
                                    onClearCache = {
                                        vm.clearTtsCache()
                                        cacheBytes = vm.ttsCacheBytes()
                                    },
                                )

                                is Screen.Profile -> ProfileScreen(
                                    view = profile,
                                    onBack = { backHome() },
                                    onMerge = { cb ->
                                        vm.mergeProfileLabels { ok ->
                                            vm.profileView { profile = it }
                                            cb(ok)
                                        }
                                    },
                                    onClear = {
                                        vm.clearProfile {
                                            vm.profileView { profile = it }
                                        }
                                    },
                                )

                                else -> ChatArea(
                                    vm = vm,
                                    s = s,
                                    micGranted = micGranted,
                                    onRequestMic = { askMic.launch(Manifest.permission.RECORD_AUDIO) },
                                    onBack = { backHome() },
                                    onPickTeacherAvatar = {
                                        pickAvatar(AvatarStore.slotForTeacher(s.teacherId))
                                    },
                                )
                            }
                        }
                    } else {
                        BootScreen(
                            s = s,
                            onSave = { vm.saveSettings(it) },
                            onRetry = { vm.boot() },
                            onSkipKey = { vm.skipKeyForNow() },
                        )
                    }

                    // 花费面板放在最外层：首页右上角菜单里有「花费统计」，
                    // 塞进 ChatArea 的话在首页点它什么都不会发生
                    if (showUsage) {
                        UsageSheet(
                            stats = sheetUsage,
                            logs = sheetLogs,
                            allTime = sheetAll,
                            onSwitch = { sheetAll = it },
                            onClear = {
                                vm.clearUsage()
                                vm.usageStats(sheetAll) { }
                                showUsage = false
                            },
                            onDismiss = { showUsage = false },
                        )
                    }
                }
            }
        }
    }

    private fun share(subject: String, text: String) {
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching { startActivity(Intent.createChooser(i, "导出会话")) }
    }
}

/**
 * 聊天页。抽出来是因为它内部有 3 种浮层状态（桌宠、跟读面板、桌宠气泡），
 * 全塞进 onCreate 的 setContent 里会看不清层次。
 *
 * v0.8 起话题面板从这里搬走了：话题在建对话时就定死，聊天中途不再换。
 */
@Composable
private fun ChatArea(
    vm: SessionEngine,
    s: UiState,
    micGranted: Boolean,
    onRequestMic: () -> Unit,
    onBack: () -> Unit,
    onPickTeacherAvatar: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        ChatScreen(
            s = s,
            hasPermission = micGranted,
            onBack = onBack,
            onRequestPermission = onRequestMic,
            onSubmit = { vm.submitSpoken() },
            onDemo = { vm.playDemo() },
            onRepeat = { vm.startRepeat() },
            onSkip = { vm.skipRepeat() },
            onReplay = { vm.replay(it) },
            onStop = { vm.stopSpeaking() },
            onToggleListen = { vm.toggleListen() },
            onUndo = { vm.undoLastUserTurn() },
            onPickTeacherAvatar = onPickTeacherAvatar,
        )
    }
}
