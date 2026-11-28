package com.sgh1101.watchinstall.wear

import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 시계 화면에 보여 줄 진행 상태 (서비스·리시버 → 화면). */
sealed interface Stage {
    data object Waiting : Stage
    data class Receiving(val progress: Float) : Stage
    data object Installing : Stage
    /** 시스템 설치 확인 창을 띄워야 함 */
    data class NeedsConfirm(val confirm: Intent) : Stage
    data class Done(val packageName: String?) : Stage
    data class Failed(val message: String) : Stage
}

object InstallBus {
    private val _stage = MutableStateFlow<Stage>(Stage.Waiting)
    val stage: StateFlow<Stage> = _stage.asStateFlow()

    /** 받을 준비 화면이 지금 보이는지. 안 보이면 설치 확인을 알림으로 띄운다. */
    @Volatile
    var screenVisible: Boolean = false

    fun set(stage: Stage) {
        _stage.value = stage
    }
}
