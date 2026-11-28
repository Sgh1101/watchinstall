package com.sgh1101.watchinstall.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sgh1101.watchinstall.adb.FoundService
import com.sgh1101.watchinstall.bt.BtWatch
import com.sgh1101.watchinstall.bt.HelperInfo
import com.sgh1101.watchinstall.bt.Protocol
import com.sgh1101.watchinstall.bt.WearLink
import com.sgh1101.watchinstall.adb.WatchAdb
import com.sgh1101.watchinstall.adb.WatchDiscovery
import com.sgh1101.watchinstall.install.ApkFile
import com.sgh1101.watchinstall.install.InstallResult
import com.sgh1101.watchinstall.install.WatchInfo
import com.sgh1101.watchinstall.install.WatchInstaller
import io.github.muntashirakon.adb.AdbPairingRequiredException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data class Connecting(val address: String) : ConnectionState
    data class Connected(val host: String, val port: Int, val info: WatchInfo) : ConnectionState
    data class Failed(val message: String, val needsPairing: Boolean = false) : ConnectionState
}

sealed interface PairingState {
    data object Idle : PairingState
    data object Pairing : PairingState
    data class Failed(val message: String) : PairingState
}

sealed interface InstallState {
    data object Idle : InstallState
    data class Uploading(val progress: Float) : InstallState
    data object Installing : InstallState
    /** 블루투스 설치: 시계 화면에서 사용자가 "설치" 를 눌러야 함 */
    data object WaitingConfirm : InstallState
    data class Succeeded(val appName: String) : InstallState
    data class Failed(val title: String, val detail: String?, val raw: String?) : InstallState
}

/** 페어링/직접 연결 입력 창 */
data class AddressDialog(
    val mode: Mode,
    val host: String = "",
    val port: String = "",
) {
    enum class Mode { PAIR, CONNECT }
}

/** 시계로 APK 를 보내는 방법 */
enum class Transport { WIFI, BLUETOOTH }

data class UiState(
    val discovering: Boolean = false,
    val services: List<FoundService> = emptyList(),
    val connection: ConnectionState = ConnectionState.Disconnected,
    val pairing: PairingState = PairingState.Idle,
    val dialog: AddressDialog? = null,
    val pairedBefore: Boolean = false,
    val apk: ApkFile? = null,
    val apkLoading: Boolean = false,
    val apkError: String? = null,
    val install: InstallState = InstallState.Idle,
    /** 마지막 설치에 쓴 방법 (설치 후 "시계에서 실행" 에 같은 방법을 쓴다) */
    val lastVia: Transport? = null,
    // ---- 블루투스
    val btWatches: List<BtWatch> = emptyList(),
    val btUnavailable: String? = null,
    val btInfo: Map<String, HelperInfo> = emptyMap(),
    val helperBusy: Boolean = false,
    val helperMessage: String? = null,
) {
    val pairingServices get() = services.filter { it.kind == FoundService.Kind.PAIRING }
    val connectServices get() = services.filter { it.kind == FoundService.Kind.CONNECT }
    val isConnected get() = connection is ConnectionState.Connected
    val installing get() = install is InstallState.Uploading || install is InstallState.Installing ||
        install is InstallState.WaitingConfirm

    /** 블루투스로 설치할 시계: 도우미가 있는 시계 중 블루투스로 가까이 연결된 것 우선 (목록이 그 순서로 정렬됨) */
    val btTarget get() = btWatches.firstOrNull { it.hasHelper }
    val canInstallBt get() = btTarget != null && apk != null && !installing
    val canInstallWifi get() = isConnected && apk != null && !installing

    /** minSdk 경고에 쓸 시계 API 레벨 */
    val watchSdk get() = (connection as? ConnectionState.Connected)?.info?.sdk
        ?: btTarget?.let { btInfo[it.nodeId]?.sdk }
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("watchinstall", Context.MODE_PRIVATE)
    private val discovery = WatchDiscovery(app)
    private val wear = WearLink(app)
    private var btPollJob: Job? = null

    private val _state = MutableStateFlow(UiState(pairedBefore = prefs.getBoolean(KEY_PAIRED, false)))
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** 자동 연결을 이미 시도한 주소 (같은 주소로 계속 재시도하지 않도록) */
    private val autoTried = mutableSetOf<String>()
    private var connectJob: Job? = null

    init {
        viewModelScope.launch {
            discovery.services.collect { services ->
                _state.update { it.copy(services = services) }
                maybeAutoConnect()
            }
        }
        viewModelScope.launch {
            discovery.running.collect { running -> _state.update { it.copy(discovering = running) } }
        }
        viewModelScope.launch {
            wear.watches.collect { list -> _state.update { it.copy(btWatches = list) } }
        }
        viewModelScope.launch {
            wear.unavailable.collect { reason -> _state.update { it.copy(btUnavailable = reason) } }
        }
        // 시계에 도우미가 새로 설치/삭제되면 바로 다시 읽는다.
        viewModelScope.launch { wear.changed.collect { refreshBluetooth() } }
        // RSA 키 생성은 느릴 수 있으니 미리 백그라운드에서 준비해 둔다.
        viewModelScope.launch(Dispatchers.IO) { runCatching { WatchAdb.get(app) } }
    }

    private suspend fun adb(): WatchAdb = withContext(Dispatchers.IO) { WatchAdb.get(getApplication()) }

    // ---------------------------------------------------------------- 검색

    fun startDiscovery() {
        discovery.start()
        wear.start()
        // 블루투스 시계는 연결/해제 알림이 따로 없어서 화면이 보이는 동안 주기적으로 다시 읽는다.
        btPollJob?.cancel()
        btPollJob = viewModelScope.launch {
            while (isActive) {
                refreshBluetoothNow()
                delay(BT_POLL_MS)
            }
        }
    }

    fun stopDiscovery() {
        discovery.stop()
        wear.stop()
        btPollJob?.cancel()
    }

    fun refreshDiscovery() {
        autoTried.clear()
        discovery.restart()
        refreshBluetooth()
    }

    private fun refreshBluetooth() {
        viewModelScope.launch { refreshBluetoothNow() }
    }

    /** 블루투스 시계 목록을 읽고, 도우미가 있는 시계는 정보(모델, Android 버전)를 물어본다. */
    private suspend fun refreshBluetoothNow() {
        val list = wear.refresh()
        val known = _state.value.btInfo
        for (w in list) {
            if (!w.hasHelper || w.nodeId in known) continue
            val info = wear.ping(w.nodeId) ?: continue
            _state.update { it.copy(btInfo = it.btInfo + (w.nodeId to info)) }
        }
    }

    // ---------------------------------------------------------------- 입력 창

    fun openPairDialog(service: FoundService?) {
        _state.update {
            it.copy(
                pairing = PairingState.Idle,
                dialog = AddressDialog(
                    AddressDialog.Mode.PAIR,
                    host = service?.host ?: lastHost().orEmpty(),
                    port = service?.port?.toString().orEmpty(),
                ),
            )
        }
    }

    fun openConnectDialog() {
        _state.update {
            it.copy(dialog = AddressDialog(AddressDialog.Mode.CONNECT, host = lastHost().orEmpty()))
        }
    }

    fun dismissDialog() = _state.update { it.copy(dialog = null, pairing = PairingState.Idle) }

    // ---------------------------------------------------------------- 페어링 / 연결

    fun pair(host: String, portText: String, code: String) {
        val port = portText.trim().toIntOrNull()
        if (host.isBlank() || port == null) {
            _state.update { it.copy(pairing = PairingState.Failed("IP 주소와 포트를 확인해 주세요.")) }
            return
        }
        if (!code.trim().matches(Regex("\\d{6}"))) {
            _state.update { it.copy(pairing = PairingState.Failed("페어링 코드는 숫자 6자리예요.")) }
            return
        }
        _state.update { it.copy(pairing = PairingState.Pairing) }
        viewModelScope.launch {
            try {
                adb().pairWith(host.trim(), port, code)
                prefs.edit().putBoolean(KEY_PAIRED, true).putString(KEY_LAST_HOST, host.trim()).apply()
                _state.update { it.copy(pairing = PairingState.Idle, dialog = null, pairedBefore = true) }
                connectAfterPairing(host.trim())
            } catch (e: Exception) {
                Log.w(TAG, "pair failed", e)
                _state.update {
                    it.copy(
                        pairing = PairingState.Failed(
                            "페어링에 실패했어요. 시계의 \"새 기기 페어링\" 화면이 열려 있는지, 코드가 맞는지 확인해 주세요." +
                                (e.message?.let { m -> "\n($m)" } ?: ""),
                        ),
                    )
                }
            }
        }
    }

    /** 페어링 직후: 같은 시계의 연결용 서비스(포트)가 보이면 바로 연결 */
    private suspend fun connectAfterPairing(host: String) {
        autoTried.clear()
        repeat(16) {
            val target = _state.value.connectServices.firstOrNull { it.host == host }
            if (target != null) {
                connect(target.host, target.port)
                return
            }
            delay(500)
        }
        _state.update {
            it.copy(
                connection = ConnectionState.Failed(
                    "페어링은 됐어요! 이제 시계의 무선 디버깅 화면에 보이는 IP 주소와 포트로 연결해 주세요.",
                ),
                dialog = AddressDialog(AddressDialog.Mode.CONNECT, host = host),
            )
        }
    }

    fun connect(service: FoundService) = connect(service.host, service.port)

    fun connectManual(host: String, portText: String) {
        val port = portText.trim().toIntOrNull()
        if (host.isBlank() || port == null) {
            _state.update { it.copy(connection = ConnectionState.Failed("IP 주소와 포트를 확인해 주세요.")) }
            return
        }
        _state.update { it.copy(dialog = null) }
        connect(host.trim(), port)
    }

    fun connect(host: String, port: Int) {
        connectJob?.cancel()
        _state.update { it.copy(connection = ConnectionState.Connecting("$host:$port")) }
        connectJob = viewModelScope.launch {
            try {
                val adb = adb()
                if (!adb.connectTo(host, port)) throw IOException("연결이 거부됐어요.")
                val info = WatchInstaller(adb).readWatchInfo()
                prefs.edit().putBoolean(KEY_PAIRED, true).putString(KEY_LAST_HOST, host).apply()
                _state.update {
                    it.copy(connection = ConnectionState.Connected(host, port, info), pairedBefore = true)
                }
            } catch (e: AdbPairingRequiredException) {
                _state.update {
                    it.copy(connection = ConnectionState.Failed("이 시계와 먼저 페어링해야 해요.", needsPairing = true))
                }
            } catch (e: Exception) {
                Log.w(TAG, "connect failed", e)
                _state.update { it.copy(connection = ConnectionState.Failed(connectErrorMessage(e))) }
            }
        }
    }

    fun disconnect() {
        connectJob?.cancel()
        viewModelScope.launch {
            adb().disconnectQuietly()
            _state.update { it.copy(connection = ConnectionState.Disconnected) }
        }
    }

    private fun maybeAutoConnect() {
        val s = _state.value
        if (!s.pairedBefore) return
        if (s.connection is ConnectionState.Connected || s.connection is ConnectionState.Connecting) return
        val last = lastHost()
        val target = s.connectServices.firstOrNull { it.host == last } ?: s.connectServices.singleOrNull() ?: return
        if (!autoTried.add(target.address)) return
        connect(target)
    }

    private fun connectErrorMessage(e: Exception): String = when (e) {
        is ConnectException, is NoRouteToHostException, is SocketTimeoutException ->
            "시계에 접속할 수 없어요. 폰과 시계가 같은 Wi-Fi 에 있는지, 무선 디버깅이 켜져 있는지 확인해 주세요."
        is InterruptedException ->
            "시계가 응답하지 않아요. 시계 화면을 켠 상태에서 다시 시도해 주세요."
        else -> "연결에 실패했어요: ${e.message ?: e.javaClass.simpleName}"
    }

    private fun lastHost(): String? = prefs.getString(KEY_LAST_HOST, null)

    // ---------------------------------------------------------------- APK

    fun selectApk(uri: Uri) {
        _state.update { it.copy(apkLoading = true, apkError = null, install = InstallState.Idle) }
        viewModelScope.launch {
            try {
                val apk = ApkFile.load(getApplication(), uri)
                _state.update { it.copy(apk = apk, apkLoading = false) }
            } catch (e: Exception) {
                Log.w(TAG, "apk load failed", e)
                _state.update {
                    it.copy(apk = null, apkLoading = false, apkError = e.message ?: "파일을 읽을 수 없어요.")
                }
            }
        }
    }

    fun install(via: Transport) = when (via) {
        Transport.WIFI -> installWifi()
        Transport.BLUETOOTH -> installBluetooth()
    }

    private fun installBluetooth() {
        val s = _state.value
        val apk = s.apk ?: return
        val watch = s.btTarget ?: return
        if (s.installing) return
        _state.update { it.copy(install = InstallState.Uploading(0f), lastVia = Transport.BLUETOOTH) }
        viewModelScope.launch {
            val result = try {
                wear.install(
                    watch = watch,
                    apk = apk,
                    onProgress = { p ->
                        _state.update {
                            it.copy(install = if (p >= 1f) InstallState.Installing else InstallState.Uploading(p))
                        }
                    },
                    onStage = { stage ->
                        when (stage) {
                            Protocol.STAGE_CONFIRM -> _state.update { it.copy(install = InstallState.WaitingConfirm) }
                            Protocol.STAGE_INSTALLING -> _state.update { it.copy(install = InstallState.Installing) }
                        }
                    },
                )
            } catch (e: Exception) {
                Log.w(TAG, "bluetooth install failed", e)
                _state.update {
                    it.copy(
                        install = InstallState.Failed(
                            title = "블루투스로 보내지 못했어요",
                            detail = "시계가 폰 가까이 있고 블루투스로 연결돼 있는지 확인해 주세요. " +
                                "시계 화면을 켜 두면 더 안정적이에요.",
                            raw = e.message ?: e.javaClass.simpleName,
                        ),
                    )
                }
                refreshBluetooth()
                return@launch
            }
            applyResult(apk, result)
        }
    }

    private fun installWifi() {
        val s = _state.value
        val apk = s.apk ?: return
        if (s.connection !is ConnectionState.Connected) return
        _state.update { it.copy(install = InstallState.Uploading(0f), lastVia = Transport.WIFI) }
        viewModelScope.launch {
            val result = try {
                WatchInstaller(adb()).install(apk) { p ->
                    _state.update {
                        it.copy(install = if (p >= 1f) InstallState.Installing else InstallState.Uploading(p))
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "install failed", e)
                val lost = !adb().isConnected
                _state.update {
                    it.copy(
                        install = InstallState.Failed(
                            title = if (lost) "시계와 연결이 끊겼어요" else "설치 중 오류가 났어요",
                            detail = if (lost) "시계 화면을 켜 두고 다시 연결한 뒤 설치해 주세요." else e.message,
                            raw = null,
                        ),
                        connection = if (lost) ConnectionState.Disconnected else it.connection,
                    )
                }
                if (lost) autoTried.clear()
                return@launch
            }
            applyResult(apk, result)
        }
    }

    private fun applyResult(apk: ApkFile, result: InstallResult) {
        _state.update {
            it.copy(
                install = when (result) {
                    InstallResult.Success -> InstallState.Succeeded(apk.label ?: apk.packageName ?: apk.displayName)
                    is InstallResult.Failure -> InstallState.Failed(
                        title = "설치에 실패했어요",
                        detail = result.explanation,
                        raw = result.raw,
                    )
                },
            )
        }
    }

    /** 설치한 앱을 시계에서 바로 실행 */
    fun launchOnWatch() {
        val s = _state.value
        val pkg = s.apk?.packageName ?: return
        if (!pkg.matches(Regex("[A-Za-z0-9_.]+"))) return // 셸 명령에 들어가므로 패키지 이름 형식만 허용
        viewModelScope.launch {
            runCatching {
                val watch = s.btTarget
                if (s.lastVia == Transport.BLUETOOTH && watch != null) {
                    wear.launch(watch.nodeId, pkg)
                } else {
                    adb().exec("monkey -p $pkg -c android.intent.category.LAUNCHER 1")
                }
            }.onFailure { Log.w(TAG, "launch failed", it) }
        }
    }

    // ---------------------------------------------------------------- 시계 도우미

    /**
     * Wi-Fi(ADB) 로 연결된 시계에 "워치 설치 도우미" 를 설치한다. (블루투스 설치를 위해 처음 한 번)
     * 도우미는 이 앱 안에 assets/wear-helper.apk 로 들어 있다.
     */
    fun installHelper() {
        val s = _state.value
        if (s.connection !is ConnectionState.Connected || s.helperBusy || s.installing) return
        _state.update { it.copy(helperBusy = true, helperMessage = null) }
        viewModelScope.launch {
            val message = try {
                val app = getApplication<Application>()
                val file = withContext(Dispatchers.IO) {
                    File(app.cacheDir, "helper/wear-helper.apk").also { f ->
                        f.parentFile?.mkdirs()
                        app.assets.open(HELPER_ASSET).use { input -> f.outputStream().use { input.copyTo(it) } }
                    }
                }
                val helper = ApkFile.fromFile(app, file, HELPER_ASSET)
                when (val r = WatchInstaller(adb()).install(helper) {}) {
                    InstallResult.Success -> "도우미를 설치했어요! 이제 Wi-Fi 없이 블루투스로도 설치할 수 있어요."
                    is InstallResult.Failure -> "도우미 설치에 실패했어요. ${r.explanation}"
                }
            } catch (e: Exception) {
                Log.w(TAG, "helper install failed", e)
                "도우미 설치 중 오류가 났어요: ${e.message ?: e.javaClass.simpleName}"
            }
            _state.update { it.copy(helperBusy = false, helperMessage = message, btInfo = emptyMap()) }
            // 시계가 새 도우미를 폰에 알리는 데 몇 초 걸린다.
            repeat(3) {
                delay(2_000)
                refreshBluetoothNow()
            }
        }
    }

    override fun onCleared() {
        discovery.stop()
        wear.stop()
    }

    companion object {
        private const val TAG = "MainViewModel"
        private const val HELPER_ASSET = "wear-helper.apk"
        private const val BT_POLL_MS = 10_000L
        private const val KEY_PAIRED = "paired"
        private const val KEY_LAST_HOST = "last_host"
    }
}
