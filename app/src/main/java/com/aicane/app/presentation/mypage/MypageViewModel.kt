package com.aicane.app.presentation.mypage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aicane.app.ble.CaneBleManager
import com.aicane.app.ble.CaneConnectionState
import com.aicane.app.domain.model.Guardian
import com.aicane.app.domain.usecase.auth.GetUserInfoUseCase
import com.aicane.app.domain.usecase.auth.LogoutUseCase
import com.aicane.app.domain.usecase.auth.RefreshUserInfoUseCase
import com.aicane.app.domain.usecase.guardian.DeleteGuardianUseCase
import com.aicane.app.domain.usecase.guardian.GetGuardiansUseCase
import com.aicane.app.domain.usecase.guardian.UpdateGuardianEmailUseCase
import com.aicane.app.domain.validation.EmailValidator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed class MypageEvent {
    object NavigateToLogin : MypageEvent()
}

@HiltViewModel
class MypageViewModel @Inject constructor(
    private val getGuardiansUseCase: GetGuardiansUseCase,
    private val deleteGuardianUseCase: DeleteGuardianUseCase,
    private val updateGuardianEmailUseCase: UpdateGuardianEmailUseCase,
    private val logoutUseCase: LogoutUseCase,
    private val getUserInfoUseCase: GetUserInfoUseCase,
    private val refreshUserInfoUseCase: RefreshUserInfoUseCase,
    private val caneBleManager: CaneBleManager,
) : ViewModel() {

    data class UiState(
        val userName: String = "",
        val userEmail: String = "",
        val guardians: List<Guardian> = emptyList(),
        // 첫 ON_RESUME의 load() 전에 빈 상태가 보이지 않도록 처음에는 로딩으로 둔다.
        val isLoading: Boolean = true,
        val errorMessage: String = "",
        val guardianToDelete: Guardian? = null,
        val guardianToEditEmail: Guardian? = null,
        val emailEditError: String = "",
        val isSavingEmail: Boolean = false,
    ) {
        // 최대 5명(백엔드 GUARDIAN_LIMIT_EXCEEDED 정책과 동일)
        val canAddGuardian: Boolean get() = guardians.size < 5
    }

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val _events = Channel<MypageEvent>()
    val events: Flow<MypageEvent> = _events.receiveAsFlow()

    /** 보호자 목록을 한 번이라도 받았는지. 다시 불러올 때는 스피너 대신 기존 목록을 유지한다. */
    private var guardiansLoaded = false

    /** 화면이 다시 보일 때마다(ON_RESUME) 호출된다. */
    fun load() {
        val (name, email) = getUserInfoUseCase()
        _uiState.update { it.copy(userName = name, userEmail = email) }
        // 서버 사용자 정보가 우선. 기기·보호자 로딩을 늦추지 않도록 별도로 실행하고,
        // 실패(구버전 서버·오프라인)하면 로컬 값을 유지한다.
        viewModelScope.launch {
            refreshUserInfoUseCase().onSuccess { (serverName, serverEmail) ->
                _uiState.update { it.copy(userName = serverName, userEmail = serverEmail) }
            }
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = !guardiansLoaded, errorMessage = "") }

            val guardianResult = getGuardiansUseCase()
            if (guardianResult.isSuccess) guardiansLoaded = true

            val error = guardianResult.exceptionOrNull()
            _uiState.update {
                it.copy(
                    guardians    = guardianResult.getOrNull() ?: it.guardians,
                    isLoading    = false,
                    errorMessage = if (error != null) "정보를 불러오지 못했습니다." else "",
                )
            }
        }
    }

    fun confirmDeleteGuardian(guardian: Guardian) { _uiState.update { it.copy(guardianToDelete = guardian) } }
    fun cancelDeleteGuardian()                { _uiState.update { it.copy(guardianToDelete = null) } }

    fun startEditGuardianEmail(guardian: Guardian) {
        _uiState.update { it.copy(guardianToEditEmail = guardian, emailEditError = "") }
    }

    fun cancelEditGuardianEmail() {
        if (_uiState.value.isSavingEmail) return
        _uiState.update { it.copy(guardianToEditEmail = null, emailEditError = "") }
    }

    /** 보호자 이메일 수정. 빈 값은 허용하지 않는다. */
    fun saveGuardianEmail(input: String) {
        val state = _uiState.value
        val guardian = state.guardianToEditEmail ?: return
        if (state.isSavingEmail) return
        val email = input.trim()
        // 이메일은 SOS 알림의 유일한 수단이라 비울 수 없다(서버도 ""를 400으로 거부).
        if (email.isEmpty()) {
            _uiState.update { it.copy(emailEditError = "이메일을 입력해주세요.") }
            return
        }
        if (!EmailValidator.isValid(email)) {
            _uiState.update { it.copy(emailEditError = "이메일 형식이 올바르지 않습니다.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingEmail = true, emailEditError = "") }
            updateGuardianEmailUseCase(guardian.guardianId, email)
                .onSuccess { updated ->
                    _uiState.update { s ->
                        s.copy(
                            guardians = s.guardians.map { if (it.guardianId == updated.guardianId) updated else it },
                            guardianToEditEmail = null,
                            isSavingEmail = false,
                        )
                    }
                }
                .onFailure {
                    _uiState.update { it.copy(isSavingEmail = false, emailEditError = "이메일을 저장하지 못했습니다.") }
                }
        }
    }

    /** 지팡이 BLE 연결 상태. 지팡이는 서버에 등록하지 않고 BLE 연결로만 다룬다. */
    val caneState: StateFlow<CaneConnectionState> = caneBleManager.state

    fun disconnectCane() = caneBleManager.disconnect()

    fun deleteGuardian() {
        val guardianId = _uiState.value.guardianToDelete?.guardianId ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(guardianToDelete = null) }
            deleteGuardianUseCase(guardianId)
                .onSuccess { load() }
                .onFailure { error ->
                    _uiState.update { it.copy(errorMessage = error.message ?: "삭제에 실패했습니다.") }
                }
        }
    }

    fun logout() {
        viewModelScope.launch {
            logoutUseCase()
            _events.send(MypageEvent.NavigateToLogin)
        }
    }
}
