package com.aicane.app.navigation

import com.aicane.app.domain.model.NavigationInstruction
import com.aicane.app.ocr.SignState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NavigationStateHolder @Inject constructor() {
    val currentInstruction: MutableStateFlow<NavigationInstruction?> = MutableStateFlow(null)
    /** 간판 확인 상태. 길안내 중이 아니면 null. */
    val signState: MutableStateFlow<SignState?> = MutableStateFlow(null)

    /** 알림의 '안내 종료'를 눌렀을 때. 열려 있는 길안내 화면이 닫히도록 알린다. */
    val stoppedByUser = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    fun reset() {
        signState.value = null
        currentInstruction.value = null
    }
}
