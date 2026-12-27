package com.sgh1101.watchinstall.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sgh1101.watchinstall.adb.FoundService
import com.sgh1101.watchinstall.install.ApkFile
import java.util.Locale

private val CardShape = RoundedCornerShape(24.dp)
private val TileShape = RoundedCornerShape(16.dp)
private val PillShape = RoundedCornerShape(50)

/** 화면에서 일어나는 동작. 화면을 ViewModel 없이도 그릴 수 있게 분리해 둔다. */
data class MainActions(
    val refresh: () -> Unit = {},
    val pickApk: () -> Unit = {},
    val openPair: (FoundService?) -> Unit = {},
    val openConnect: () -> Unit = {},
    val connect: (FoundService) -> Unit = {},
    val disconnect: () -> Unit = {},
    val installBluetooth: () -> Unit = {},
    val installWifi: () -> Unit = {},
    val launchOnWatch: () -> Unit = {},
)

@Composable
fun MainScreen(vm: MainViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()

    val pickApk = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::selectApk)
    }

    MainContent(
        state,
        MainActions(
            refresh = vm::refreshDiscovery,
            pickApk = {
                pickApk.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream"))
            },
            openPair = vm::openPairDialog,
            openConnect = vm::openConnectDialog,
            connect = { vm.connect(it) },
            disconnect = vm::disconnect,
            installBluetooth = vm::installViaBluetooth,
            installWifi = vm::install,
            launchOnWatch = vm::launchOnWatch,
        ),
    )

    state.dialog?.let { dialog ->
        AddressDialogView(
            dialog = dialog,
            pairing = state.pairing,
            onDismiss = vm::dismissDialog,
            onPair = vm::pair,
            onConnect = vm::connectManual,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainContent(state: UiState, actions: MainActions) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                title = {
                    Column {
                        Text("워치 설치", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            "갤럭시 워치에 앱을 설치해요",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = actions.refresh) {
                        Icon(Icons.Default.Refresh, contentDescription = "시계 다시 찾기")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { HeroCard(state) }
            item { StepRail(done = listOf(state.isConnected, state.apk != null, state.install is InstallState.Succeeded)) }
            item { ConnectionCard(state, actions) }
            item { ApkCard(state, onPick = actions.pickApk) }
            item {
                InstallCard(
                    state,
                    onInstallBluetooth = actions.installBluetooth,
                    onInstall = actions.installWifi,
                    onLaunch = actions.launchOnWatch,
                )
            }
            item { HelpCard(initiallyExpanded = !state.pairedBefore) }
        }
    }
}

// -------------------------------------------------------------------- 상단 상태 카드

private data class Hero(
    val title: String,
    val subtitle: String,
    val container: Color,
    val content: Color,
    val icon: ImageVector,
)

@Composable
private fun heroOf(state: UiState): Hero {
    val scheme = MaterialTheme.colorScheme
    return when (val c = state.connection) {
        is ConnectionState.Connected -> Hero(
            title = "${c.info.model} 연결됨",
            subtitle = "${c.host}:${c.port}",
            container = scheme.tertiaryContainer,
            content = scheme.onTertiaryContainer,
            icon = Icons.Default.CheckCircle,
        )
        is ConnectionState.Connecting -> Hero(
            title = "연결하는 중…",
            subtitle = c.address,
            container = scheme.primaryContainer,
            content = scheme.onPrimaryContainer,
            icon = Icons.Default.Watch,
        )
        is ConnectionState.Failed -> Hero(
            title = "연결하지 못했어요",
            subtitle = "아래 안내를 확인해 주세요",
            container = scheme.errorContainer,
            content = scheme.onErrorContainer,
            icon = Icons.Default.ErrorOutline,
        )
        ConnectionState.Disconnected -> Hero(
            title = if (state.helperReady == true) "블루투스로 설치할 준비가 됐어요" else "시계를 찾고 있어요",
            subtitle = if (state.pairedBefore) "무선 디버깅을 켜 두면 자동으로 연결돼요" else "처음이라면 시계를 먼저 페어링해 주세요",
            container = scheme.surfaceContainerHigh,
            content = scheme.onSurface,
            icon = Icons.Default.Watch,
        )
    }
}

@Composable
private fun HeroCard(state: UiState) {
    val hero = heroOf(state)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = hero.container),
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(hero.content.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(hero.icon, contentDescription = null, tint = hero.content, modifier = Modifier.size(28.dp))
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    hero.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = hero.content,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    hero.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = hero.content.copy(alpha = 0.8f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 연결 → APK → 설치 진행 상황 */
@Composable
private fun StepRail(done: List<Boolean>) {
    val labels = listOf("연결", "APK", "설치")
    Row(Modifier.fillMaxWidth()) {
        labels.forEachIndexed { i, label ->
            val isDone = done[i]
            val isActive = !isDone && (i == 0 || done[i - 1])
            val dotColor = when {
                isDone -> MaterialTheme.colorScheme.tertiary
                isActive -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.outlineVariant
            }
            val textColor = if (isDone || isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier.size(12.dp).clip(CircleShape).background(dotColor),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = textColor,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

// -------------------------------------------------------------------- 1. 연결

@Composable
private fun ConnectionCard(state: UiState, actions: MainActions) {
    SectionCard(step = 1, title = "시계 연결", done = state.isConnected) {
        ConnectionContent(state, actions)
    }
}

@Composable
private fun ConnectionContent(state: UiState, actions: MainActions) {
    val c = state.connection
    if (c is ConnectionState.Connected) {
        Text(
            buildString {
                if (c.info.androidVersion.isNotEmpty()) append("Android ${c.info.androidVersion}")
                c.info.sdk?.let { append(" · API $it") }
            }.ifEmpty { "연결되어 있어요" },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        OutlinedButton(onClick = actions.disconnect, shape = RoundedCornerShape(14.dp)) { Text("연결 끊기") }
        return
    }

    when (c) {
        is ConnectionState.Connecting -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
            Text("${c.address} 에 연결하는 중…")
        }

        is ConnectionState.Failed -> Banner(
            icon = Icons.Default.ErrorOutline,
            text = c.message,
            container = MaterialTheme.colorScheme.errorContainer,
            content = MaterialTheme.colorScheme.onErrorContainer,
        )

        else -> Text(
            if (state.pairedBefore) "같은 Wi-Fi 에서 무선 디버깅이 켜진 시계를 찾고 있어요."
            else "처음이라면 아래 '처음 설정하기'를 따라 시계의 무선 디버깅을 켜 주세요.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (state.pairingServices.isNotEmpty()) {
        Spacer(Modifier.height(16.dp))
        GroupLabel("페어링 대기 중")
        state.pairingServices.forEach { s ->
            DeviceRow(s, actionLabel = "페어링") { actions.openPair(s) }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (state.connectServices.isNotEmpty()) {
        Spacer(Modifier.height(16.dp))
        GroupLabel("무선 디버깅이 켜진 시계")
        state.connectServices.forEach { s ->
            DeviceRow(s, actionLabel = "연결") { actions.connect(s) }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (state.services.isEmpty() && state.discovering) {
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                "같은 Wi-Fi 에서 시계를 찾는 중…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    Spacer(Modifier.height(16.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FilledTonalButton(onClick = { actions.openPair(null) }, shape = RoundedCornerShape(14.dp)) {
            Text("코드로 페어링")
        }
        OutlinedButton(onClick = actions.openConnect, shape = RoundedCornerShape(14.dp)) {
            Text("IP로 연결")
        }
    }
}

@Composable
private fun GroupLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun DeviceRow(service: FoundService, actionLabel: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = TileShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.Wifi,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    service.address,
                    style = MaterialTheme.typography.bodyLarge,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    service.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onClick, shape = RoundedCornerShape(12.dp)) { Text(actionLabel) }
        }
    }
}

// -------------------------------------------------------------------- 2. APK

@Composable
private fun ApkCard(state: UiState, onPick: () -> Unit) {
    SectionCard(step = 2, title = "APK 선택", done = state.apk != null) {
        val apk = state.apk
        when {
            state.apkLoading -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text("APK 를 읽는 중…")
            }

            state.apkError != null -> Banner(
                icon = Icons.Default.ErrorOutline,
                text = state.apkError,
                container = MaterialTheme.colorScheme.errorContainer,
                content = MaterialTheme.colorScheme.onErrorContainer,
            )

            apk != null -> ApkDetails(apk, watchSdk = (state.connection as? ConnectionState.Connected)?.info?.sdk)

            else -> Text(
                "시계에 설치할 APK 를 골라 주세요. 파일 관리자에서 APK 를 \"공유 → 워치 설치\" 로 보내도 돼요.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(16.dp))
        FilledTonalButton(onClick = onPick, shape = RoundedCornerShape(14.dp)) {
            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (apk == null) "APK 파일 고르기" else "다른 파일 고르기")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ApkDetails(apk: ApkFile, watchSdk: Int?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(TileShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                (apk.label ?: apk.displayName).firstOrNull()?.uppercase() ?: "A",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                apk.label ?: apk.displayName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            apk.packageName?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    Spacer(Modifier.height(12.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        apk.versionName?.let { Pill("버전 $it") }
        apk.versionCode?.let { Pill("코드 $it") }
        Pill(formatSize(apk.sizeBytes))
        apk.minSdk?.let { Pill("minSdk $it") }
    }

    Spacer(Modifier.height(12.dp))
    if (apk.isWatchApp) {
        Banner(
            icon = Icons.Default.CheckCircle,
            text = "워치용 앱이에요",
            container = MaterialTheme.colorScheme.tertiaryContainer,
            content = MaterialTheme.colorScheme.onTertiaryContainer,
        )
    } else {
        Banner(
            icon = Icons.Default.Warning,
            text = "워치 기능(android.hardware.type.watch)이 없어요. 폰용 앱이면 시계에서 제대로 안 보일 수 있어요.",
            container = MaterialTheme.colorScheme.secondaryContainer,
            content = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
    if (watchSdk != null && apk.minSdk != null && apk.minSdk > watchSdk) {
        Spacer(Modifier.height(8.dp))
        Banner(
            icon = Icons.Default.ErrorOutline,
            text = "이 앱은 API ${apk.minSdk} 이상이 필요한데 시계는 API $watchSdk 예요. 설치되지 않을 거예요.",
            container = MaterialTheme.colorScheme.errorContainer,
            content = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
}

@Composable
private fun Pill(text: String) {
    Surface(shape = PillShape, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
        )
    }
}

// -------------------------------------------------------------------- 3. 설치

@Composable
private fun InstallCard(
    state: UiState,
    onInstallBluetooth: () -> Unit,
    onInstall: () -> Unit,
    onLaunch: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    SectionCard(step = 3, title = "설치", done = state.install is InstallState.Succeeded) {
        when (val i = state.install) {
            InstallState.Idle -> Text(
                when {
                    state.apk == null -> "먼저 APK 를 골라 주세요."
                    state.helperReady == true || state.isConnected -> "준비됐어요! 아래 버튼으로 설치하세요."
                    else -> "시계를 연결하거나 블루투스 도우미를 확인해 주세요."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )

            is InstallState.Uploading -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("시계로 보내는 중", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text(
                        "${(i.progress * 100).toInt()}%",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = scheme.primary,
                    )
                }
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(progress = { i.progress }, modifier = Modifier.fillMaxWidth())
            }

            InstallState.Installing -> {
                Text("시계에서 설치하는 중…", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            InstallState.WaitingWatchConfirm -> {
                Banner(
                    icon = Icons.Default.TouchApp,
                    text = "시계 화면에서 '설치'를 눌러 주세요",
                    container = scheme.primaryContainer,
                    content = scheme.onPrimaryContainer,
                )
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            is InstallState.Succeeded -> {
                Banner(
                    icon = Icons.Default.CheckCircle,
                    text = "${i.appName} 설치 완료!",
                    container = scheme.tertiaryContainer,
                    content = scheme.onTertiaryContainer,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = onLaunch, shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("시계에서 실행")
                }
            }

            is InstallState.Failed -> {
                Banner(
                    icon = Icons.Default.ErrorOutline,
                    text = i.title,
                    container = scheme.errorContainer,
                    content = scheme.onErrorContainer,
                )
                i.detail?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(it, style = MaterialTheme.typography.bodyMedium)
                }
                i.raw?.let {
                    Spacer(Modifier.height(10.dp))
                    SelectionContainer {
                        Surface(shape = TileShape, color = scheme.surfaceContainerHighest, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                it,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                }
            }
        }

        if (state.helperReady == false) {
            Spacer(Modifier.height(16.dp))
            Banner(
                icon = Icons.Default.Warning,
                text = "블루투스 설치에는 시계의 '워치 설치 도우미'가 필요해요. 아래 '처음 설정하기'를 참고하세요.",
                container = scheme.secondaryContainer,
                content = scheme.onSecondaryContainer,
            )
        }

        Spacer(Modifier.height(18.dp))
        Button(
            onClick = onInstallBluetooth,
            enabled = state.canInstallBluetooth,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            Icon(Icons.Default.Bluetooth, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("블루투스로 설치", style = MaterialTheme.typography.titleSmall)
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = onInstall,
            enabled = state.canInstall,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            Icon(Icons.Default.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Wi-Fi(무선 디버깅)로 설치")
        }
    }
}

// -------------------------------------------------------------------- 도움말

@Composable
private fun HelpCard(initiallyExpanded: Boolean) {
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.InstallMobile, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text(
                    "처음 설정하기",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
            }
            AnimatedVisibility(expanded) {
                Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HelpStep(1, "시계 설정 → 시계 정보 → 소프트웨어 정보 → \"소프트웨어 버전\" 을 7번 눌러 개발자 옵션을 켜요.")
                    HelpStep(2, "설정 → 개발자 옵션 에서 \"ADB 디버깅\" 과 \"무선 디버깅\" 을 켜요.")
                    HelpStep(3, "시계를 이 폰과 같은 Wi-Fi 에 연결해요. (설정 → 연결 → Wi-Fi)")
                    HelpStep(4, "무선 디버깅 → \"새 기기 페어링\" 을 누르면 6자리 코드가 나와요. 앱에 시계가 나타나면 \"페어링\" 을 눌러 코드를 입력해요.")
                    HelpStep(5, "페어링이 끝나면 자동으로 연결돼요. 다음부터는 무선 디버깅만 켜 두면 바로 연결돼요.")
                    HelpStep(6, "블루투스로 설치하려면 시계에 '워치 설치 도우미'를 한 번 설치해요. 도우미 APK 를 고르고 'Wi-Fi(무선 디버깅)로 설치'를 한 번 하면 돼요.")
                    HorizontalDivider()
                    Text(
                        "팁: 설치하는 동안 시계 화면을 켜 두세요. 화면이 꺼지면 Wi-Fi 가 꺼져서 연결이 끊길 수 있어요. " +
                            "무선 디버깅 포트는 시계를 다시 켤 때마다 바뀌어요.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun HelpStep(n: Int, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "$n",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(top = 2.dp))
    }
}

// -------------------------------------------------------------------- 입력 창

@Composable
private fun AddressDialogView(
    dialog: AddressDialog,
    pairing: PairingState,
    onDismiss: () -> Unit,
    onPair: (String, String, String) -> Unit,
    onConnect: (String, String) -> Unit,
) {
    val isPair = dialog.mode == AddressDialog.Mode.PAIR
    var host by remember(dialog) { mutableStateOf(dialog.host) }
    var port by remember(dialog) { mutableStateOf(dialog.port) }
    var code by remember(dialog) { mutableStateOf("") }
    val busy = pairing is PairingState.Pairing

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        shape = RoundedCornerShape(28.dp),
        title = { Text(if (isPair) "시계와 페어링" else "IP 주소로 연결", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (isPair) "시계의 무선 디버깅 → \"새 기기 페어링\" 화면에 나온 정보를 입력하세요."
                    else "시계의 무선 디버깅 화면 위쪽에 나온 \"IP 주소 및 포트\" 를 입력하세요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it.trim() },
                    label = { Text("IP 주소") },
                    placeholder = { Text("192.168.0.12") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                OutlinedTextField(
                    value = port,
                    onValueChange = { port = it.filter(Char::isDigit).take(5) },
                    label = { Text("포트") },
                    placeholder = { Text("37123") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                if (isPair) {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it.filter(Char::isDigit).take(6) },
                        label = { Text("페어링 코드 (6자리)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    )
                }
                if (pairing is PairingState.Failed) {
                    Text(pairing.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                enabled = !busy,
                shape = RoundedCornerShape(14.dp),
                onClick = { if (isPair) onPair(host, port, code) else onConnect(host, port) },
            ) { Text(if (isPair) "페어링" else "연결") }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text("취소") }
        },
    )
}

// -------------------------------------------------------------------- 공통

@Composable
private fun SectionCard(step: Int, title: String, done: Boolean, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StepBadge(step, done)
                Spacer(Modifier.width(12.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(16.dp))
            content()
        }
    }
}

@Composable
private fun StepBadge(step: Int, done: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val bg = if (done) scheme.tertiary else scheme.primaryContainer
    val fg = if (done) scheme.onTertiary else scheme.onPrimaryContainer
    Box(
        modifier = Modifier.size(28.dp).clip(CircleShape).background(bg),
        contentAlignment = Alignment.Center,
    ) {
        if (done) {
            Icon(Icons.Default.Done, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
        } else {
            Text("$step", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = fg)
        }
    }
}

@Composable
private fun Banner(icon: ImageVector, text: String, container: Color, content: Color) {
    Surface(shape = TileShape, color = container, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = content, modifier = Modifier.weight(1f))
        }
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0)
    bytes >= 1024 -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}
