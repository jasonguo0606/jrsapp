package com.jrsapp.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.jrsapp.BuildConfig
import com.jrsapp.ui.theme.JrsColors
import com.jrsapp.update.UpdateInstaller
import com.jrsapp.update.UpdateStage
import com.jrsapp.update.UpdateState
import com.jrsapp.update.UpdateViewModel
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
internal fun UpdateMessageHost(messages: SnackbarHostState) {
    SnackbarHost(messages, modifier = Modifier.padding(bottom = 24.dp)) { data ->
        Surface(
            color = JrsColors.CardFooter, shape = CircleShape,
            border = BorderStroke(1.dp, JrsColors.Outline), shadowElevation = 6.dp
        ) {
            Row(
                Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.CheckCircle, null, Modifier.size(18.dp), tint = JrsColors.Accent)
                Text(data.visuals.message, color = JrsColors.TextPrimary, fontSize = 14.sp)
            }
        }
    }
}

@Composable
internal fun HomeActionsMenu(
    onRefresh: () -> Unit,
    messages: SnackbarHostState,
    vm: UpdateViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val state by vm.state.collectAsStateWithLifecycle()
    var expanded by remember { mutableStateOf(false) }
    var showing by rememberSaveable { mutableStateOf(false) }
    var canInstall by remember { mutableStateOf(false) }
    var installError by remember { mutableStateOf(false) }
    LaunchedEffect(lifecycle, vm) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            vm.checkIfDue()
            canInstall = UpdateInstaller.canInstall(context)
        }
    }

    val checking = state.stage == UpdateStage.CHECKING
    Box {
        IconButton(onClick = { expanded = true }) {
            if (showing && checking) {
                CircularProgressIndicator(Modifier.size(20.dp), color = JrsColors.Accent, strokeWidth = 2.dp)
            } else {
                Box {
                    Icon(Icons.Rounded.MoreHoriz,
                        contentDescription = if (state.hasNewerVersion) "更多，有新版本" else "更多",
                        modifier = Modifier.size(28.dp), tint = JrsColors.TextPrimary)
                    if (state.hasNewerVersion) {
                        Box(Modifier.align(Alignment.TopEnd).size(7.dp).background(JrsColors.Accent, CircleShape))
                    }
                }
            }
        }
        DropdownMenu(
            expanded = expanded, onDismissRequest = { expanded = false },
            modifier = Modifier.widthIn(min = 164.dp),
            offset = DpOffset((-8).dp, (-2).dp),
            shape = RoundedCornerShape(16.dp),
            containerColor = JrsColors.CardFooter, tonalElevation = 0.dp,
            border = BorderStroke(1.dp, JrsColors.Outline)
        ) {
            DropdownMenuItem(
                text = { Text("刷新赛程", color = JrsColors.TextPrimary) },
                leadingIcon = { Icon(Icons.Rounded.Refresh, null, tint = JrsColors.TextSecondary) },
                onClick = {
                    expanded = false
                    onRefresh()
                }
            )
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = JrsColors.Outline)
            DropdownMenuItem(
                text = {
                    Text(state.menuLabel, color = if (state.hasNewerVersion) JrsColors.Accent else JrsColors.TextPrimary)
                },
                leadingIcon = { Icon(Icons.Rounded.SystemUpdate, null, tint = JrsColors.TextSecondary) },
                onClick = {
                    expanded = false
                    messages.currentSnackbarData?.dismiss()
                    installError = false
                    showing = true
                    if (!state.available) vm.check()
                }
            )
        }
    }

    // Automatic checks stay silent. A manual check only opens a dialog if there's something to do.
    if (!showing || checking || state.stage == UpdateStage.IDLE) return
    if (state.upToDate) {
        LaunchedEffect(Unit) {
            showing = false
            scope.launch { messages.showSnackbar("已是最新版本") }
        }
        return
    }

    val release = state.release
    val downloading = state.stage == UpdateStage.DOWNLOADING
    val ready = state.stage == UpdateStage.READY
    val dismiss = {
        if (downloading) vm.pause()
        showing = false
    }
    AlertDialog(
        onDismissRequest = dismiss,
        containerColor = JrsColors.Card,
        title = {
            Text(when {
                ready -> "更新已就绪"
                downloading -> "正在下载更新"
                state.hasNewerVersion -> "发现新版本 ${release?.version}"
                else -> "检查更新"
            }, color = JrsColors.TextPrimary, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("当前版本  ${BuildConfig.VERSION_NAME}", color = JrsColors.TextSecondary)
                when {
                    state.error != null -> Text(state.error!!, color = JrsColors.Error)
                    downloading -> {
                        LinearProgressIndicator(progress = { state.percent / 100f }, modifier = Modifier.fillMaxWidth())
                        Text(if (state.percent == 100) "正在校验安装包…" else "已下载 ${state.percent}% · 暂停后可继续",
                            color = JrsColors.TextSecondary)
                    }
                    ready -> Text(if (canInstall) "安装包校验通过，点击安装后请在系统弹窗中确认。"
                        else "请先允许 JRS直播 安装未知应用，再返回此处确认安装。", color = JrsColors.TextPrimary)
                    release != null && state.available -> {
                        val size = String.format(Locale.ROOT, "%.1f MB", release.size / 1048576.0)
                        Text("安装包 $size · 使用当前网络下载", color = JrsColors.TextSecondary)
                        Text(release.notes.ifBlank { "本次发布未填写更新说明。" }, color = JrsColors.TextPrimary)
                    }
                    release != null -> Text("体验版仅查看更新信息，不安装正式版。", color = JrsColors.TextSecondary)
                }
                if (installError) Text("无法打开系统安装界面，请检查安装权限后重试。", color = JrsColors.Error)
            }
        },
        dismissButton = {
            if (state.available || state.error != null) {
                TextButton(onClick = dismiss) {
                    Text(if (downloading) "暂停下载" else "稍后", color = JrsColors.TextSecondary)
                }
            }
        },
        confirmButton = {
            when {
                downloading -> TextButton(onClick = { showing = false }) { Text("收起") }
                ready -> Button(onClick = {
                    installError = runCatching {
                        val apk = state.apk
                        when {
                            apk == null || !apk.isFile -> vm.download()
                            UpdateInstaller.canInstall(context) -> UpdateInstaller.install(context, apk)
                            else -> UpdateInstaller.openSettings(context)
                        }
                    }.isFailure
                }) { Text(if (canInstall) "安装更新" else "去授权") }
                state.stage == UpdateStage.FAILED -> Button(onClick = {
                    if (state.available) vm.download() else vm.check()
                }) { Text("重试") }
                state.available -> Button(onClick = vm::download) { Text("下载更新") }
                else -> TextButton(onClick = dismiss) { Text("关闭") }
            }
        }
    )
}

private val UpdateState.menuLabel: String
    get() = when {
        stage == UpdateStage.DOWNLOADING -> "下载中 $percent%"
        stage == UpdateStage.READY -> "安装更新"
        stage == UpdateStage.CHECKING -> "正在检查…"
        hasNewerVersion -> "发现新版本"
        else -> "检查更新"
    }
