package com.sgh1101.watchinstall.wear

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 시계 화면에 보여 줄 현재 상태 (같은 프로세스 안에서만 공유) */
object InstallStatus {
    private val _text = MutableStateFlow("폰에서 앱을 보내면 여기서 설치를 도와드려요.")
    val text: StateFlow<String> = _text.asStateFlow()

    fun set(message: String) {
        _text.value = message
    }
}
