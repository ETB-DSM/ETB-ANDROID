package com.aicane.app.presentation.navigation

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import com.aicane.app.ble.CaneBleManager
import com.aicane.app.ble.CaneCommandDispatcher
import com.aicane.app.ble.CaneConnectionState
import com.aicane.app.ble.CommandResult
import com.aicane.app.domain.model.NavigationAction
import com.aicane.app.domain.model.NavigationEndOutcome
import com.aicane.app.domain.model.NavigationInstruction
import com.aicane.app.domain.usecase.navigation.FetchRouteUseCase
import com.aicane.app.domain.usecase.navigation.UpdateSessionStatusUseCase
import com.aicane.app.navigation.NavigationConfig
import com.aicane.app.navigation.NavigationStateHolder
import com.aicane.app.ocr.SignState
import com.aicane.app.service.NavigationService
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.location.LocationServices
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import kotlin.coroutines.resume

sealed class NavigationEvent {
    data class NavigateToEnd(val outcome: NavigationEndOutcome) : NavigationEvent()
}

@HiltViewModel
class NavigationViewModel @Inject constructor(
    private val fetchRouteUseCase: FetchRouteUseCase,
    private val updateStatusUseCase: UpdateSessionStatusUseCase,
    private val stateHolder: NavigationStateHolder,
    private val config: NavigationConfig,
    private val caneBleManager: CaneBleManager,
    private val caneCommandDispatcher: CaneCommandDispatcher,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    data class UiState(
        val instruction: NavigationInstruction? = null,
        val caneState: CaneConnectionState = CaneConnectionState.Idle,
        val caneResult: CommandResult? = null,
        val isLoading: Boolean = false,
        val errorMessage: String = "",
        val signState: SignState? = null,
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val _events = Channel<NavigationEvent>()
    val events: Flow<NavigationEvent> = _events.receiveAsFlow()

    // 지팡이 연결 화면에 다녀오면 화면이 다시 구성되며 startNavigation이 재호출된다.
    // 서비스 · 위치 업데이트가 중복 시작되지 않도록, 경로 조회가 진행 중이거나 성공했으면 다시 시작하지 않는다.
    // 경로 조회가 실패하면 false로 되돌려 재진입 시 다시 시도할 수 있게 한다.
    private var navigationStarted = false
    private var startJob: Job? = null
    /** 이 화면이 시작한 세션. 서비스에 남아 있는 이전 세션의 안내(도착)는 무시한다. */
    private var activeSessionId: String? = null

    init {
        viewModelScope.launch {
            caneBleManager.state.collect { state -> _uiState.update { it.copy(caneState = state) } }
        }
        viewModelScope.launch {
            caneCommandDispatcher.lastResult.collect { result -> _uiState.update { it.copy(caneResult = result) } }
        }
        viewModelScope.launch {
            stateHolder.stoppedByUser.collect {
                startJob?.cancel()
                _events.send(NavigationEvent.NavigateToEnd(NavigationEndOutcome.CANCELED))
            }
        }
        viewModelScope.launch {
            stateHolder.signState.collect { sign -> _uiState.update { it.copy(signState = sign) } }
        }
        viewModelScope.launch {
            stateHolder.currentInstruction.collect { instruction ->
                if (instruction != null && instruction.sessionId != activeSessionId) return@collect
                _uiState.update { it.copy(instruction = instruction, isLoading = false) }
                if (instruction?.action == NavigationAction.ARRIVED) {
                    _events.send(NavigationEvent.NavigateToEnd(NavigationEndOutcome.ARRIVED))
                }
            }
        }
    }

    fun retrySignCheck() = NavigationService.retrySignCheck(context)

    @SuppressLint("MissingPermission")
    fun startNavigation(sessionId: String, destLat: Double, destLng: Double, destRadius: Double, targetText: String) {
        if (navigationStarted) return
        navigationStarted = true
        activeSessionId = sessionId
        startJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = "") }

            val fusedClient = LocationServices.getFusedLocationProviderClient(context)
            val startLocation = suspendCancellableCoroutine { cont ->
                fusedClient.lastLocation
                    .addOnSuccessListener { loc -> cont.resume(loc) }
                    .addOnFailureListener { cont.resume(null) }
            }
            val startLat = startLocation?.latitude ?: destLat
            val startLng = startLocation?.longitude ?: destLng

            fetchRouteUseCase(startLat, startLng, destLat, destLng)
                .onSuccess { steps ->
                    config.sessionId         = sessionId
                    config.targetText        = targetText
                    config.steps             = steps
                    config.destinationLat    = destLat
                    config.destinationLng    = destLng
                    config.destinationRadius = destRadius
                    stateHolder.reset()
                    context.startForegroundService(Intent(context, NavigationService::class.java))
                }
                .onFailure { error ->
                    navigationStarted = false
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = error.message ?: "경로를 불러오지 못했습니다.")
                    }
                }
        }
    }

    fun cancelNavigation(sessionId: String) {
        // 경로 조회 중이면 늦게 끝나 서비스가 다시 켜지지 않게 먼저 취소한다.
        startJob?.cancel()
        // STOP이 서버 응답을 기다리지 않도록 서비스부터 끝낸다.
        context.stopService(Intent(context, NavigationService::class.java))
        stateHolder.reset()
        viewModelScope.launch {
            launch(NonCancellable) { updateStatusUseCase(sessionId, "canceled") }
            _events.send(NavigationEvent.NavigateToEnd(NavigationEndOutcome.CANCELED))
        }
    }
}
