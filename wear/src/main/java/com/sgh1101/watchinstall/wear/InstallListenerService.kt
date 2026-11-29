package com.sgh1101.watchinstall.wear

import android.util.Log
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import com.sgh1101.watchinstall.protocol.WatchStatus
import com.sgh1101.watchinstall.protocol.WearProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 폰이 `/install/<크기>` 채널을 열면 APK 를 받아서 설치를 시작한다.
 */
class InstallListenerService : WearableListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onChannelOpened(channel: ChannelClient.Channel) {
        val size = WearProtocol.parseInstallPath(channel.path) ?: return
        val phoneNodeId = channel.nodeId
        Log.i(TAG, "channel opened, size=$size")
        InstallStatus.set(InstallStatus.Phase.RECEIVING, "폰에서 앱을 받는 중…")

        scope.launch {
            val channelClient = Wearable.getChannelClient(this@InstallListenerService)
            val messageClient = Wearable.getMessageClient(this@InstallListenerService)
            try {
                if (!packageManager.canRequestPackageInstalls()) {
                    throw SecurityException("UNKNOWN_SOURCES_NOT_ALLOWED")
                }
                channelClient.getInputStream(channel).await().use { input ->
                    PackageInstallHelper.install(this@InstallListenerService, input, size, phoneNodeId)
                }
                // 여기서부터는 InstallStatusReceiver 가 결과를 보낸다.
                InstallStatus.set(InstallStatus.Phase.INSTALLING, "시계에서 설치를 준비하는 중…")
            } catch (e: Exception) {
                Log.w(TAG, "install failed", e)
                val code = when (e) {
                    is SecurityException -> "UNKNOWN_SOURCES_NOT_ALLOWED"
                    else -> "RECEIVE_FAILED"
                }
                val text = when (code) {
                    "UNKNOWN_SOURCES_NOT_ALLOWED" ->
                        "시계에서 이 앱의 '알 수 없는 앱 설치'가 허용되지 않았어요."
                    else -> "폰에서 받는 중 오류가 났어요. 다시 시도해 주세요."
                }
                InstallStatus.set(InstallStatus.Phase.FAILED, text)
                messageClient.sendMessage(
                    phoneNodeId,
                    WearProtocol.PATH_RESULT,
                    WatchStatus.Failure(code, e.message ?: text).encode(),
                )
            }
        }
    }

    companion object {
        private const val TAG = "InstallListener"
    }
}
