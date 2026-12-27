package com.sgh1101.watchinstall.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

class WearMainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val status by InstallStatus.state.collectAsState()
                WearHelperScreen(status)
            }
        }
    }
}

private val Accent = Color(0xFF9FC6FF)
private val Success = Color(0xFF8FD6A8)
private val Warn = Color(0xFFFFC857)
private val Failure = Color(0xFFFF8A80)
private val Muted = Color(0xFFB8BEC8)

@Composable
internal fun WearHelperScreen(status: InstallStatus.State) {
    val (icon, color, title) = when (status.phase) {
        InstallStatus.Phase.IDLE -> Triple(Icons.Default.Watch, Accent, "설치 도우미")
        InstallStatus.Phase.RECEIVING -> Triple(Icons.Default.Download, Accent, "받는 중")
        InstallStatus.Phase.CONFIRM -> Triple(Icons.Default.TouchApp, Warn, "확인해 주세요")
        InstallStatus.Phase.INSTALLING -> Triple(Icons.Default.Watch, Accent, "설치 중")
        InstallStatus.Phase.SUCCESS -> Triple(Icons.Default.CheckCircle, Success, "설치 완료")
        InstallStatus.Phase.FAILED -> Triple(Icons.Default.ErrorOutline, Failure, "실패했어요")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IconBubble(icon, color)
        Spacer(Modifier.height(10.dp))
        Text(
            title,
            color = color,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            status.message,
            color = Muted,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun IconBubble(icon: ImageVector, color: Color) {
    Box(
        modifier = Modifier
            .size(64.dp)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(32.dp))
    }
}
