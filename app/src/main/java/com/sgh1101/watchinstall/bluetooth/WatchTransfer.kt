package com.sgh1101.watchinstall.bluetooth

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.sgh1101.watchinstall.install.ApkFile
import com.sgh1101.watchinstall.install.InstallResult
import com.sgh1101.watchinstall.protocol.WatchStatus
import com.sgh1101.watchinstall.protocol.WearProtocol
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * 블루투스(Wear Data Layer)로 APK 를 시계 도우미 앱에 보내고, 설치 결과를 기다린다.
 * 시계 도우미 앱이 설치되어 있어야 한다.
 */
class WatchTransfer(context: Context) {
    private val appContext = context.applicationContext
    private val capabilityClient = Wearable.getCapabilityClient(appContext)
    private val channelClient = Wearable.getChannelClient(appContext)
    private val messageClient = Wearable.getMessageClient(appContext)

    /** 도우미 앱이 설치된 시계의 노드 id. 없으면 null. */
    suspend fun findHelperNode(): String? = withContext(Dispatchers.IO) {
        val info = capabilityClient
            .getCapability(WearProtocol.CAPABILITY, CapabilityClient.FILTER_REACHABLE)
            .await()
        (info.nodes.firstOrNull { it.isNearby } ?: info.nodes.firstOrNull())?.id
    }

    /**
     * APK 를 보내고 시계의 최종 결과를 돌려준다.
     *
     * @param onProgress 전송 진행률 (0f..1f)
     * @param onConfirmNeeded 시계에서 설치 확인 창이 떴을 때 호출
     */
    suspend fun install(
        apk: ApkFile,
        onProgress: (Float) -> Unit,
        onConfirmNeeded: () -> Unit,
    ): InstallResult = withContext(Dispatchers.IO) {
        val nodeId = findHelperNode() ?: throw IOException("시계에 도우미 앱이 없어요.")
        val size = apk.file.length()

        val finalStatus = CompletableDeferred<WatchStatus>()
        val listener = object : MessageClient.OnMessageReceivedListener {
            override fun onMessageReceived(event: MessageEvent) {
                if (event.sourceNodeId != nodeId) return
                val status = WatchStatus.decode(event.data) ?: return
                when (event.path) {
                    WearProtocol.PATH_STATUS -> if (status == WatchStatus.Confirm) onConfirmNeeded()
                    WearProtocol.PATH_RESULT -> finalStatus.complete(status)
                }
            }
        }
        messageClient.addListener(listener).await()
        try {
            val channel = channelClient.openChannel(nodeId, WearProtocol.installPath(size)).await()
            try {
                channelClient.getOutputStream(channel).await().use { out ->
                    apk.file.inputStream().buffered().use { input ->
                        val buf = ByteArray(64 * 1024)
                        var sent = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            sent += n
                            onProgress((sent.toFloat() / size).coerceIn(0f, 1f))
                        }
                    }
                }
            } finally {
                runCatching { channelClient.close(channel).await() }
            }

            // 시계가 설치를 끝낼 때까지 기다린다 (설치 확인까지 포함해 최대 10분).
            val status = withTimeout(10 * 60_000L) { finalStatus.await() }
            when (status) {
                WatchStatus.Success -> InstallResult.Success
                is WatchStatus.Failure -> InstallResult.Failure(status.code, status.message, status.message)
                WatchStatus.Confirm -> InstallResult.Failure("UNKNOWN", "시계 응답을 해석할 수 없어요.", "")
            }
        } finally {
            messageClient.removeListener(listener)
        }
    }

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { cont.resume(it) }
        addOnFailureListener { cont.resumeWithException(it) }
    }
}
