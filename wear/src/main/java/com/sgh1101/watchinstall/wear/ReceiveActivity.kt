package com.sgh1101.watchinstall.wear

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.google.android.gms.wearable.Wearable

/**
 * "폰에서 받는 중" 화면.
 * 폰 앱이 설치를 시작하면 이 화면을 원격으로 연다. 설치 확인 창은 화면이 보일 때만 바로 띄울 수 있어서
 * (Android 의 백그라운드 액티비티 실행 제한) 전송하는 동안 이 화면을 켜 둔다.
 */
class ReceiveActivity : ComponentActivity() {

    private var canInstall by mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 전송 중 화면이 꺼지지 않게
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }
        handleIntent(intent)

        setContent {
            MaterialTheme {
                val stage by InstallBus.stage.collectAsStateWithLifecycle()
                ReceiveScreen(
                    stage = stage,
                    canInstall = canInstall,
                    onAllow = ::openUnknownSourcesSettings,
                    onConfirm = ::showConfirm,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        InstallBus.screenVisible = true
        canInstall = packageManager.canRequestPackageInstalls()
    }

    override fun onPause() {
        InstallBus.screenVisible = false
        super.onPause()
    }

    /** 폰이 연 경우: watchinstall://receive?from=<폰 노드>&id=<전송 id> → 준비됐다고 알린다. */
    private fun handleIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "watchinstall") return
        val phone = data.getQueryParameter("from") ?: return
        val id = data.getQueryParameter("id").orEmpty()
        InstallBus.set(Stage.Waiting)
        Wearable.getMessageClient(this).sendMessage(phone, Protocol.READY, id.toByteArray(Charsets.UTF_8))
            .addOnFailureListener { Log.w(TAG, "ready failed", it) }
    }

    private fun showConfirm(confirm: Intent) {
        runCatching { startActivity(confirm) }.onFailure { Log.w(TAG, "confirm failed", it) }
    }

    private fun openUnknownSourcesSettings() {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
    }

    companion object {
        private const val TAG = "ReceiveActivity"
    }
}

@Composable
private fun ReceiveScreen(
    stage: Stage,
    canInstall: Boolean,
    onAllow: () -> Unit,
    onConfirm: (Intent) -> Unit,
) {
    // 확인 창은 상태가 바뀔 때 한 번만 띄운다.
    var shownFor by remember { mutableStateOf<Intent?>(null) }
    LaunchedEffect(stage) {
        if (stage is Stage.NeedsConfirm && shownFor !== stage.confirm) {
            shownFor = stage.confirm
            onConfirm(stage.confirm)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colors.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        when (stage) {
            Stage.Waiting -> {
                CircularProgressIndicator(modifier = Modifier.size(36.dp))
                Spacer(Modifier.height(10.dp))
                Centered("폰에서 보내기를 기다리는 중")
            }

            is Stage.Receiving -> {
                CircularProgressIndicator(progress = stage.progress, modifier = Modifier.size(48.dp))
                Spacer(Modifier.height(10.dp))
                Centered("받는 중 ${(stage.progress * 100).toInt()}%")
            }

            Stage.Installing -> {
                CircularProgressIndicator(modifier = Modifier.size(36.dp))
                Spacer(Modifier.height(10.dp))
                Centered("설치 준비 중")
            }

            is Stage.NeedsConfirm -> {
                Centered("\"설치\" 를 눌러 주세요")
                Spacer(Modifier.height(8.dp))
                Chip(
                    onClick = { onConfirm(stage.confirm) },
                    label = { Text("설치 확인 열기") },
                    colors = ChipDefaults.primaryChipColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            is Stage.Done -> Centered("설치 완료!\n${stage.packageName.orEmpty()}")

            is Stage.Failed -> Centered(stage.message)
        }

        if (!canInstall) {
            Spacer(Modifier.height(12.dp))
            Centered("처음 한 번 \"알 수 없는 앱 설치\" 를 허용해야 해요", small = true)
            Spacer(Modifier.height(6.dp))
            Chip(
                onClick = onAllow,
                label = { Text("허용하러 가기") },
                colors = ChipDefaults.secondaryChipColors(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun Centered(text: String, small: Boolean = false) {
    Text(
        text = text,
        textAlign = TextAlign.Center,
        style = if (small) MaterialTheme.typography.caption2 else MaterialTheme.typography.body1,
        modifier = Modifier.fillMaxWidth(),
    )
}
