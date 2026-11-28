package com.sgh1101.watchinstall.bt

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.wear.remote.interactions.RemoteActivityHelper
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.CapabilityInfo
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.sgh1101.watchinstall.install.ApkFile
import com.sgh1101.watchinstall.install.InstallResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** 폰과 블루투스(Wear OS Data Layer)로 연결된 시계 */
data class BtWatch(
    val nodeId: String,
    val name: String,
    /** 블루투스로 직접 연결됨 (false 면 클라우드/Wi-Fi 경유일 수 있음) */
    val nearby: Boolean,
    /** 시계에 "워치 설치 도우미" 가 설치돼 있음 */
    val hasHelper: Boolean,
)

/**
 * 블루투스로 시계를 자동으로 찾고, 시계 도우미 앱으로 APK 를 보내 설치한다.
 *
 * 갤럭시 워치는 ADB 블루투스 디버깅을 지원하지 않아서(Wear OS 2 전용 기능),
 * 대신 폰·시계에 같은 applicationId 로 설치된 앱끼리 쓰는 Wearable Data Layer 를 쓴다.
 */
class WearLink(context: Context) :
    MessageClient.OnMessageReceivedListener,
    CapabilityClient.OnCapabilityChangedListener {

    private val app = context.applicationContext
    private val nodeClient = Wearable.getNodeClient(app)
    private val capabilityClient = Wearable.getCapabilityClient(app)
    private val messageClient = Wearable.getMessageClient(app)
    private val channelClient = Wearable.getChannelClient(app)

    private val _watches = MutableStateFlow<List<BtWatch>>(emptyList())
    val watches: StateFlow<List<BtWatch>> = _watches.asStateFlow()

    /** Data Layer 를 쓸 수 없을 때(Play 서비스 없음 등) 이유 */
    private val _unavailable = MutableStateFlow<String?>(null)
    val unavailable: StateFlow<String?> = _unavailable.asStateFlow()

    /** 도우미 설치/삭제 등으로 시계 목록이 바뀌었을 수 있음 */
    private val _changed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val changed: SharedFlow<Unit> = _changed.asSharedFlow()

    /** 답을 기다리는 요청들. 키 = "경로|id" */
    private val waiting = ConcurrentHashMap<String, CompletableDeferred<String>>()

    @Volatile
    private var stageListener: ((transferId: String, stage: String) -> Unit)? = null

    private var listening = false

    fun start() {
        if (listening) return
        listening = true
        runCatching {
            messageClient.addListener(this)
            capabilityClient.addListener(this, Protocol.CAPABILITY)
        }.onFailure { Log.w(TAG, "listener failed", it) }
    }

    fun stop() {
        if (!listening) return
        listening = false
        runCatching {
            messageClient.removeListener(this)
            capabilityClient.removeListener(this, Protocol.CAPABILITY)
        }
    }

    /** 블루투스로 연결된 시계와 도우미 설치 여부를 다시 읽는다. */
    suspend fun refresh(): List<BtWatch> {
        val list = try {
            val connected = nodeClient.connectedNodes.await()
            val withHelper = capabilityClient
                .getCapability(Protocol.CAPABILITY, CapabilityClient.FILTER_REACHABLE)
                .await().nodes.map { it.id }.toSet()
            _unavailable.value = null
            connected
                .map { BtWatch(it.id, it.displayName, it.isNearby, it.id in withHelper) }
                .sortedWith(compareByDescending<BtWatch> { it.hasHelper }.thenByDescending { it.nearby })
        } catch (e: Exception) {
            Log.w(TAG, "refresh failed", e)
            _unavailable.value = "블루투스 시계 연결(Wear OS Data Layer)을 쓸 수 없어요. " +
                "Google Play 서비스와 Galaxy Wearable 앱이 설치돼 있는지 확인해 주세요."
            emptyList()
        }
        _watches.value = list
        return list
    }

    /** 시계 도우미에게 시계 정보를 묻는다. 답이 없으면 null. */
    suspend fun ping(nodeId: String): HelperInfo? {
        val answer = expect(Protocol.PONG, nodeId)
        return try {
            messageClient.sendMessage(nodeId, Protocol.PING, ByteArray(0)).await()
            withTimeoutOrNull(PING_TIMEOUT_MS) { answer.await() }?.let(BtMessages::parsePong)
        } catch (e: Exception) {
            Log.w(TAG, "ping failed", e)
            null
        } finally {
            waiting.remove(key(Protocol.PONG, nodeId))
        }
    }

    /**
     * APK 를 블루투스로 시계에 보내 설치한다.
     *
     * 1. 시계에 "받는 중" 화면을 원격으로 연다 (설치 확인 창을 띄우려면 화면이 보여야 함)
     * 2. Data Layer 채널로 APK 를 보낸다
     * 3. 시계에서 사용자가 "설치" 를 누르면 결과가 돌아온다
     */
    suspend fun install(
        watch: BtWatch,
        apk: ApkFile,
        onProgress: (Float) -> Unit,
        onStage: (String) -> Unit,
    ): InstallResult {
        val id = UUID.randomUUID().toString().substring(0, 8)
        val ready = expect(Protocol.READY, id)
        val result = expect(Protocol.RESULT, id)
        stageListener = { tid, stage -> if (tid == id) onStage(stage) }
        var channel: ChannelClient.Channel? = null
        try {
            runCatching {
                val phoneId = nodeClient.localNode.await().id
                openReceiverScreen(watch.nodeId, phoneId, id)
            }.onFailure { Log.w(TAG, "remote activity failed", it) }
            // 화면이 안 열려도 전송은 한다 (그때는 시계에 알림으로 설치 확인이 뜬다)
            withTimeoutOrNull(READY_TIMEOUT_MS) { ready.await() }

            val ch = channelClient.openChannel(watch.nodeId, Protocol.CHANNEL_APK).await()
            channel = ch
            val out = channelClient.getOutputStream(ch).await()
            withContext(Dispatchers.IO) {
                val size = apk.file.length()
                DataOutputStream(BufferedOutputStream(out, CHUNK)).use { data ->
                    data.writeInt(Protocol.MAGIC)
                    data.writeUTF(id)
                    data.writeLong(size)
                    data.writeUTF(apk.packageName.orEmpty())
                    apk.file.inputStream().use { input ->
                        val buf = ByteArray(CHUNK)
                        var sent = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            data.write(buf, 0, n)
                            sent += n
                            onProgress(sent.toFloat() / size)
                        }
                    }
                    data.flush()
                }
            }
            onProgress(1f)

            val raw = withTimeoutOrNull(RESULT_TIMEOUT_MS) { result.await() }
                ?: return InstallResult.Failure("BT_TIMEOUT", null, "시계에서 결과가 오지 않았어요.")
            return BtMessages.parseResult(raw)
        } finally {
            stageListener = null
            waiting.remove(key(Protocol.READY, id))
            waiting.remove(key(Protocol.RESULT, id))
            channel?.let { runCatching { channelClient.close(it) } }
        }
    }

    /** 설치한 앱을 시계에서 실행 */
    suspend fun launch(nodeId: String, packageName: String) {
        messageClient.sendMessage(nodeId, Protocol.LAUNCH, packageName.toByteArray(Charsets.UTF_8)).await()
    }

    private suspend fun openReceiverScreen(watchId: String, phoneId: String, transferId: String) {
        val intent = Intent(Intent.ACTION_VIEW)
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .setData(
                Uri.Builder().scheme("watchinstall").authority("receive")
                    .appendQueryParameter("from", phoneId)
                    .appendQueryParameter("id", transferId)
                    .build(),
            )
        val executor = Executors.newSingleThreadExecutor()
        try {
            withContext(Dispatchers.IO) {
                RemoteActivityHelper(app, executor).startRemoteActivity(intent, watchId)
                    .get(REMOTE_OPEN_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            }
        } finally {
            executor.shutdown()
        }
    }

    private fun key(path: String, id: String) = "$path|$id"

    private fun expect(path: String, id: String): CompletableDeferred<String> =
        CompletableDeferred<String>().also { waiting[key(path, id)] = it }

    override fun onMessageReceived(event: MessageEvent) {
        val text = String(event.data, Charsets.UTF_8)
        when (event.path) {
            Protocol.PONG -> waiting[key(Protocol.PONG, event.sourceNodeId)]?.complete(text)
            Protocol.READY -> waiting[key(Protocol.READY, text.trim())]?.complete(text)
            Protocol.STATUS -> {
                val (id, stage) = BtMessages.splitId(text)
                stageListener?.invoke(id, stage.trim())
            }
            Protocol.RESULT -> {
                val (id, body) = BtMessages.splitId(text)
                waiting[key(Protocol.RESULT, id)]?.complete(body)
            }
        }
    }

    override fun onCapabilityChanged(info: CapabilityInfo) {
        _changed.tryEmit(Unit)
    }

    companion object {
        private const val TAG = "WearLink"
        private const val CHUNK = 64 * 1024
        private const val PING_TIMEOUT_MS = 5_000L
        private const val READY_TIMEOUT_MS = 8_000L
        private const val REMOTE_OPEN_TIMEOUT_MS = 10_000L
        // 사용자가 시계에서 "설치" 를 누를 때까지 기다린다.
        private const val RESULT_TIMEOUT_MS = 5 * 60_000L
    }
}
