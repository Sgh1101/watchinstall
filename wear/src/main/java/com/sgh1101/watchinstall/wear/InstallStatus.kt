package com.sgh1101.watchinstall.wear

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 시계 화면에 보여 줄 현재 상태 (같은 프로세스 안에서만 공유) */
object InstallStatus {
    enum class Phase { IDLE, RECEIVING, CONFIRM, INSTALLING, SUCCESS, FAILED }

    data class State(val phase: Phase, val message: String)

    private val _state = MutableStateFlow(
        State(Phase.IDLE, "폰에서 앱을 보내면\n여기서 설치를 도와드려요."),
    )
    val state: StateFlow<State> = _state.asStateFlow()

    fun set(phase: Phase, message: String) {
        _state.value = State(phase, message)
    }
}
