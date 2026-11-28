package com.sgh1101.watchinstall.wear

import android.content.Intent
import android.os.Build
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 폰에서 블루투스(Data Layer)로 오는 요청을 받는다.
 *  - APK 채널: 파일로 받은 뒤 [SessionInstaller] 로 설치
 *  - PING: 시계 정보 응답
 *  - LAUNCH: 설치한 앱 실행
 *
 * WearableListenerService 의 콜백은 백그라운드 스레드에서 불리므로 여기서 블로킹 I/O 를 해도 된다.
 */
class ReceiverService : WearableListenerService() {

    override fun onChannelOpened(channel: ChannelClient.Channel) {
        if (channel.path != Protocol.CHANNEL_APK) return
        val channels = Wearable.getChannelClient(this)
        val phone = channel.nodeId
        var transferId = ""
        try {
            val input = Tasks.await(channels.getInputStream(channel), 30, TimeUnit.SECONDS)
            val file = File(cacheDir, "incoming.apk")
            var packageName: String? = null
            DataInputStream(BufferedInputStream(input, 64 * 1024)).use { data ->
                require(data.readInt() == Protocol.MAGIC) { "알 수 없는 데이터를 받았어요." }
                transferId = data.readUTF()
                val size = data.readLong()
                packageName = data.readUTF().ifEmpty { null }
                require(size in 1..MAX_APK_SIZE) { "APK 크기가 올바르지 않아요." }

                InstallBus.set(Stage.Receiving(0f))
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var left = size
                    var lastReported = 0f
                    while (left > 0) {
                        val n = data.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                        if (n < 0) throw EOFException("전송이 중간에 끊겼어요.")
                        out.write(buf, 0, n)
                        left -= n
                        val p = 1f - left.toFloat() / size
                        if (p - lastReported >= 0.02f || left == 0L) {
                            lastReported = p
                            InstallBus.set(Stage.Receiving(p))
                        }
                    }
                }
            }

            InstallBus.set(Stage.Installing)
            send(phone, Protocol.STATUS, "$transferId\n${Protocol.STAGE_INSTALLING}")
            SessionInstaller.install(this, file, packageName, phone, transferId)
        } catch (e: Exception) {
            Log.w(TAG, "receive failed", e)
            val msg = e.message ?: e.javaClass.simpleName
            InstallBus.set(Stage.Failed("받기 실패: $msg"))
            send(phone, Protocol.RESULT, "$transferId\nFAIL\nHELPER_RECEIVE_FAILED\n$msg")
        } finally {
            runCatching { Tasks.await(channels.close(channel), 5, TimeUnit.SECONDS) }
        }
    }

    override fun onMessageReceived(event: MessageEvent) {
        when (event.path) {
            Protocol.PING -> {
                val version = runCatching {
                    val info = packageManager.getPackageInfo(packageName, 0)
                    if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
                }.getOrDefault(0L)
                send(
                    event.sourceNodeId,
                    Protocol.PONG,
                    "${Build.MODEL}\n${Build.VERSION.RELEASE}\n${Build.VERSION.SDK_INT}\n$version",
                )
            }

            Protocol.LAUNCH -> {
                val pkg = String(event.data, Charsets.UTF_8)
                val launch = packageManager.getLaunchIntentForPackage(pkg)
                if (launch == null) {
                    Log.w(TAG, "no launcher activity for $pkg")
                    return
                }
                runCatching { startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { Log.w(TAG, "launch failed", it) }
            }
        }
    }

    private fun send(node: String, path: String, text: String) {
        Wearable.getMessageClient(this).sendMessage(node, path, text.toByteArray(Charsets.UTF_8))
            .addOnFailureListener { Log.w(TAG, "send $path failed", it) }
    }

    companion object {
        private const val TAG = "ReceiverService"
        private const val MAX_APK_SIZE = 1L shl 31 // 2 GB
    }
}
