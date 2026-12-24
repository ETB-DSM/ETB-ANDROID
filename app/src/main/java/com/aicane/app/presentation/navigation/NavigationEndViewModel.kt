package com.aicane.app.presentation.navigation

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import com.aicane.app.ble.CaneBleManager
import com.aicane.app.ble.CaneConnectionState
import com.aicane.app.navigation.NavigationStateHolder
import com.aicane.app.ocr.SignState
import com.aicane.app.service.NavigationService
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

/** 도착 화면. 길안내 서비스는 사용자가 이 화면을 벗어날 때까지 간판 확인을 유지한다. */
@HiltViewModel
class NavigationEndViewModel @Inject constructor(
    stateHolder: NavigationStateHolder,
    bleManager: CaneBleManager,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    val signState: StateFlow<SignState?> = stateHolder.signState
    val caneState: StateFlow<CaneConnectionState> = bleManager.state

    fun retrySignCheck() = NavigationService.retrySignCheck(context)

    fun finish() {
        context.stopService(Intent(context, NavigationService::class.java))
    }
}
