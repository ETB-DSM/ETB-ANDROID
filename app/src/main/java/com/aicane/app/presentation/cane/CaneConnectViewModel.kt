package com.aicane.app.presentation.cane

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aicane.app.ble.AuthResult
import com.aicane.app.ble.BlePermissions
import com.aicane.app.ble.CaneBleManager
import com.aicane.app.ble.CaneBleSpec
import com.aicane.app.ble.CaneConnectionState
import com.aicane.app.ble.CaneResponse
import com.aicane.app.ble.ScannedCane
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class CaneConnectViewModel @Inject constructor(
    private val bleManager: CaneBleManager,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    data class UiState(
        val bleSupported: Boolean = true,
        val hasPermission: Boolean = false,
        val bluetoothEnabled: Boolean = false,
        /** Android 11 이하에서 위치 서비스가 켜져 있는지 (12+는 항상 true) */
        val locationServiceOn: Boolean = true,
        val connection: CaneConnectionState = CaneConnectionState.Idle,
        val devices: List<ScannedCane> = emptyList(),
        val lastResponse: CaneResponse? = null,
        val code: String = "",
        val isSubmitting: Boolean = false,
        /** 인증 요청 자체가 실패했을 때 메시지 (틀린 번호는 AuthReason으로 표시) */
        val authError: String = "",
    ) {
        val prerequisitesMet: Boolean get() = bleSupported && hasPermission && bluetoothEnabled && locationServiceOn
    }

    private val _uiState = MutableStateFlow(UiState(bleSupported = bleManager.isBleSupported))
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private var autoScanned = false

    init {
        viewModelScope.launch {
            bleManager.state.collect { state -> _uiState.update { it.copy(connection = state) } }
        }
        viewModelScope.launch {
            bleManager.scanResults.collect { devices -> _uiState.update { it.copy(devices = devices) } }
        }
        viewModelScope.launch {
            bleManager.lastResponse.collect { response -> _uiState.update { it.copy(lastResponse = response) } }
        }
    }

    /** 화면 진입 · 복귀 · 권한/블루투스 요청 결과 후 호출. 전제조건이 처음 충족되면 자동으로 스캔한다. */
    fun refreshPrerequisites() {
        _uiState.update {
            it.copy(
                bleSupported = bleManager.isBleSupported,
                hasPermission = BlePermissions.hasAll(context),
                bluetoothEnabled = bleManager.isBluetoothEnabled,
                locationServiceOn = BlePermissions.isLocationServiceSatisfied(context),
            )
        }
        val state = _uiState.value
        if (state.prerequisitesMet && !autoScanned && state.connection is CaneConnectionState.Idle) {
            autoScanned = true
            bleManager.startScan()
        }
    }

    fun startScan() = bleManager.startScan()

    fun connect(device: ScannedCane) {
        _uiState.update { it.copy(code = "", authError = "") }
        bleManager.connect(device)
    }

    /** 실패 화면의 "다시 연결". 기기를 알면 그 기기로, 모르면 다시 스캔. */
    fun retry() {
        val failed = _uiState.value.connection as? CaneConnectionState.Failed
        val device = failed?.device
        if (device != null) connect(device) else startScan()
    }

    fun disconnect() = bleManager.disconnect()

    fun onCodeChange(input: String) {
        val digits = input.filter { it in '0'..'9' }.take(CaneBleSpec.AUTH_CODE_LENGTH)
        _uiState.update { it.copy(code = digits, authError = "") }
    }

    fun submitCode() {
        val code = _uiState.value.code
        if (!CaneBleSpec.isValidAuthCode(code) || _uiState.value.isSubmitting) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true, authError = "") }
            val result = bleManager.authenticate(code)
            _uiState.update {
                when (result) {
                    AuthResult.SUCCESS       -> it.copy(isSubmitting = false, code = "")
                    AuthResult.WRONG_CODE    -> it.copy(isSubmitting = false, code = "")
                    AuthResult.NOT_CONNECTED -> it.copy(isSubmitting = false, authError = "지팡이 연결이 끊겼습니다.")
                    AuthResult.ERROR         -> it.copy(isSubmitting = false, authError = "인증 요청을 보내지 못했습니다. 다시 시도해주세요.")
                }
            }
        }
    }
}
