package com.sgh1101.watchinstall.protocol

/**
 * 폰 앱과 시계 도우미 앱이 주고받는 규약.
 *
 * 폰 → 시계: Wear Data Layer 채널. 경로는 `/install/<APK 크기(바이트)>`, 내용은 APK 바이트 그대로.
 * 시계 → 폰: 메시지. 경로는 [PATH_STATUS] 또는 [PATH_RESULT].
 */
object WearProtocol {
    /** 시계 도우미 앱이 선언하는 기능 이름 (watch 쪽 res/values/wear.xml 과 같아야 함) */
    const val CAPABILITY = "watchinstall_installer"

    const val PATH_INSTALL_PREFIX = "/install/"
    const val PATH_STATUS = "/install/status"
    const val PATH_RESULT = "/install/result"

    fun installPath(sizeBytes: Long): String = "$PATH_INSTALL_PREFIX$sizeBytes"

    /** `/install/123` → 123. 설치 경로가 아니면 null. */
    fun parseInstallPath(path: String?): Long? {
        if (path == null || !path.startsWith(PATH_INSTALL_PREFIX)) return null
        if (path == PATH_STATUS || path == PATH_RESULT) return null
        return path.removePrefix(PATH_INSTALL_PREFIX).toLongOrNull()?.takeIf { it >= 0 }
    }
}

/** 시계 → 폰 메시지 */
sealed interface WatchStatus {
    /** 시계에서 설치 확인 창을 띄웠어요. 시계 화면에서 "설치"를 눌러야 해요. */
    data object Confirm : WatchStatus

    data object Success : WatchStatus

    /** [code] 는 INSTALL_FAILED_... 같은 설치 오류 코드(없으면 STATUS_<n>). */
    data class Failure(val code: String, val message: String) : WatchStatus

    fun encode(): ByteArray = when (this) {
        Confirm -> "CONFIRM"
        Success -> "OK"
        is Failure -> "FAIL:$code\n$message"
    }.toByteArray(Charsets.UTF_8)

    companion object {
        fun decode(bytes: ByteArray): WatchStatus? {
            val text = String(bytes, Charsets.UTF_8)
            return when {
                text == "CONFIRM" -> Confirm
                text == "OK" -> Success
                text.startsWith("FAIL:") -> {
                    val body = text.removePrefix("FAIL:")
                    Failure(code = body.substringBefore('\n'), message = body.substringAfter('\n', ""))
                }
                else -> null
            }
        }
    }
}
