package com.sgh1101.watchinstall.bt

/**
 * 폰 앱 ↔ 시계 도우미 Data Layer 규약.
 * 시계 쪽 `wear/.../Protocol.kt` 와 값이 같아야 한다.
 */
object Protocol {
    const val CAPABILITY = "watchinstall_receiver"

    /** 폰 → 시계: APK 전송 채널. 헤더(MAGIC, 전송 id, 크기, 패키지 이름) 뒤에 APK 바이트. */
    const val CHANNEL_APK = "/watchinstall/apk"
    const val MAGIC = 0x57494E53 // "WINS"

    /** 폰 → 시계: 정보 요청. 시계 → 폰: PONG "모델\nAndroid 버전\nSDK\n도우미 versionCode" */
    const val PING = "/watchinstall/ping"
    const val PONG = "/watchinstall/pong"

    /** 시계 → 폰: 받을 준비 화면이 열림. 내용 = 전송 id */
    const val READY = "/watchinstall/ready"

    /** 시계 → 폰: 진행 단계. "전송 id\n단계" */
    const val STATUS = "/watchinstall/status"
    const val STAGE_INSTALLING = "INSTALLING"
    const val STAGE_CONFIRM = "CONFIRM"

    /** 시계 → 폰: 결과. "전송 id\nOK\n패키지" 또는 "전송 id\nFAIL\n코드\n메시지" */
    const val RESULT = "/watchinstall/result"

    /** 폰 → 시계: 설치한 앱 실행. 내용 = 패키지 이름 */
    const val LAUNCH = "/watchinstall/launch"
}
