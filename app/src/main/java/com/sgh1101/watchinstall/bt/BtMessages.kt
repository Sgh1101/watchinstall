package com.sgh1101.watchinstall.bt

import com.sgh1101.watchinstall.install.InstallResult

/** 시계 도우미가 PONG 으로 알려 주는 정보 */
data class HelperInfo(
    val model: String,
    val androidVersion: String,
    val sdk: Int?,
    val helperVersion: Long?,
)

/** 시계 도우미 메시지 해석 (Android 의존성 없음 → 단위 테스트 가능) */
object BtMessages {

    fun parsePong(payload: String): HelperInfo {
        val p = payload.split('\n')
        return HelperInfo(
            model = p.getOrNull(0).orEmpty().ifBlank { "알 수 없는 시계" },
            androidVersion = p.getOrNull(1).orEmpty(),
            sdk = p.getOrNull(2)?.trim()?.toIntOrNull(),
            helperVersion = p.getOrNull(3)?.trim()?.toLongOrNull(),
        )
    }

    /** "id\n..." 에서 전송 id 와 나머지를 나눈다. */
    fun splitId(payload: String): Pair<String, String> {
        val i = payload.indexOf('\n')
        return if (i < 0) payload to "" else payload.substring(0, i) to payload.substring(i + 1)
    }

    /**
     * RESULT 메시지(전송 id 를 뗀 나머지)를 설치 결과로 바꾼다.
     *  - "OK\n패키지"
     *  - "FAIL\n코드\n메시지"
     */
    fun parseResult(body: String): InstallResult {
        val p = body.split('\n', limit = 3)
        return when (p.getOrNull(0)) {
            "OK" -> InstallResult.Success
            "FAIL" -> {
                val code = p.getOrNull(1).orEmpty().ifBlank { "UNKNOWN" }
                val message = p.getOrNull(2)?.trim()?.ifEmpty { null }
                InstallResult.Failure(code, message, listOfNotNull(code, message).joinToString(": "))
            }
            else -> InstallResult.Failure("UNKNOWN", body.ifBlank { null }, body)
        }
    }
}
