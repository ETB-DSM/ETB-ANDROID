package com.aicane.app.presentation.navigation

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import com.aicane.app.ble.CaneBleManager
import com.aicane.app.ble.CaneCommandDispatcher
import com.aicane.app.ble.CaneConnectionState
import com.aicane.app.ble.CommandResult
import com.aicane.app.domain.model.DeviceStatus
import com.aicane.app.domain.model.NavigationAction
import com.aicane.app.domain.model.NavigationEndOutcome
import com.aicane.app.domain.model.NavigationInstruction
import com.aicane.app.domain.usecase.device.GetDeviceStatusUseCase
import com.aicane.app.domain.usecase.device.GetPairedDeviceIdUseCase
import com.aicane.app.domain.usecase.navigation.FetchRouteUseCase
import com.aicane.app.domain.usecase.navigation.UpdateSessionStatusUseCase
import com.aicane.app.navigation.NavigationConfig
import com.aicane.app.navigation.NavigationStateHolder
import com.aicane.app.service.NavigationService
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.location.LocationServices
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import kotlin.coroutines.resume

private const val DEVICE_STATUS_POLL_MS = 30_000L

sealed class NavigationEvent {
    data class NavigateToEnd(val outcome: NavigationEndOutcome) : NavigationEvent()
}

@HiltViewModel
class NavigationViewModel @Inject constructor(
    private val fetchRouteUseCase: FetchRouteUseCase,
    private val updateStatusUseCase: UpdateSessionStatusUseCase,
    private val getPairedDeviceIdUseCase: GetPairedDeviceIdUseCase,
    private val getDeviceStatusUseCase: GetDeviceStatusUseCase,
    private val stateHolder: NavigationStateHolder,
    private val config: NavigationConfig,
    private val caneBleManager: CaneBleManager,
    private val caneCommandDispatcher: CaneCommandDispatcher,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    data class UiState(
        val instruction: NavigationInstruction? = null,
        val deviceStatus: DeviceStatus? = null,
        val caneState: CaneConnectionState = CaneConnectionState.Idle,
        val caneResult: CommandResult? = null,
        val isLoading: Boolean = false,
        val errorMessage: String = "",
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val _events = Channel<NavigationEvent>()
    val events: Flow<NavigationEvent> = _events.receiveAsFlow()

    // 지팡이 연결 화면에 다녀오면 화면이 다시 구성되며 startNavigation이 재호출된다.
    // 서비스 · 위치 업데이트가 중복 시작되지 않도록, 경로 조회가 진행 중이거나 성공했으면 다시 시작하지 않는다.
    // 경로 조회가 실패하면 false로 되돌려 재진입 시 다시 시도할 수 있게 한다.
    private var navigationStarted = false
    private var deviceStatusPollJob: Job? = null

    init {
        viewModelScope.launch {
            caneBleManager.state.collect { state -> _uiState.update { it.copy(caneState = state) } }
        }
        viewModelScope.launch {
            caneCommandDispatcher.lastResult.collect { result -> _uiState.update { it.copy(caneResult = result) } }
        }
        viewModelScope.launch {
            stateHolder.currentInstruction.collect { instruction ->
                _uiState.update { it.copy(instruction = instruction, isLoading = false) }
                if (instruction?.action == NavigationAction.ARRIVED) {
                    _events.send(NavigationEvent.NavigateToEnd(NavigationEndOutcome.ARRIVED))
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun startNavigation(sessionId: String, destLat: Double, destLng: Double, destRadius: Double) {
        if (navigationStarted) return
        navigationStarted = true
        viewModelScope.launch {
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

        if (deviceStatusPollJob == null) {
            deviceStatusPollJob = getPairedDeviceIdUseCase()?.let { deviceId -> pollDeviceStatus(deviceId) }
        }
    }

    private fun pollDeviceStatus(deviceId: String): Job =
        viewModelScope.launch {
            while (isActive) {
                getDeviceStatusUseCase(deviceId)
                    .onSuccess { status -> _uiState.update { it.copy(deviceStatus = status) } }
                delay(DEVICE_STATUS_POLL_MS)
            }
        }

    fun cancelNavigation(sessionId: String) {
        viewModelScope.launch {
            runCatching { updateStatusUseCase(sessionId, "canceled") }
            context.stopService(Intent(context, NavigationService::class.java))
            stateHolder.reset()
            _events.send(NavigationEvent.NavigateToEnd(NavigationEndOutcome.CANCELED))
        }
    }
}
