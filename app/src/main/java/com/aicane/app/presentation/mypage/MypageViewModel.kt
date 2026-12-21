package com.aicane.app.presentation.mypage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aicane.app.ble.CaneBleManager
import com.aicane.app.ble.CaneConnectionState
import com.aicane.app.domain.model.Guardian
import com.aicane.app.domain.model.GuardianErrorKind
import com.aicane.app.domain.model.GuardianException
import com.aicane.app.domain.model.guardianErrorMessage
import com.aicane.app.domain.usecase.auth.GetUserInfoUseCase
import com.aicane.app.domain.usecase.auth.LogoutUseCase
import com.aicane.app.domain.usecase.auth.RefreshUserInfoUseCase
import com.aicane.app.domain.usecase.guardian.DeleteGuardianUseCase
import com.aicane.app.domain.usecase.guardian.GetGuardiansUseCase
import com.aicane.app.domain.usecase.guardian.SendGuardianCodeUseCase
import com.aicane.app.domain.usecase.guardian.UpdateGuardianEmailUseCase
import com.aicane.app.domain.validation.EmailValidator
import com.aicane.app.domain.validation.isSelfEmail
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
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
import javax.inject.Inject

sealed class MypageEvent {
    object NavigateToLogin : MypageEvent()
}

@HiltViewModel
class MypageViewModel @Inject constructor(
    private val getGuardiansUseCase: GetGuardiansUseCase,
    private val deleteGuardianUseCase: DeleteGuardianUseCase,
    private val updateGuardianEmailUseCase: UpdateGuardianEmailUseCase,
    private val sendGuardianCodeUseCase: SendGuardianCodeUseCase,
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
        /** 이메일 수정·인증 다이얼로그: 인증 코드를 보낸 이메일(앞뒤 공백 제거). null이면 아직 보내지 않았다. */
        val codeSentTo: String? = null,
        val codeExpiresMin: Int = 5,
        /** 다시 받기까지 남은 초. */
        val resendRemainingSec: Int = 0,
        val isSendingCode: Boolean = false,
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

    private var resendTimer: Job? = null
    /** 진행 중인 코드 발송과 그 주소. 이메일을 바꾸거나 다이얼로그를 닫으면 취소해, 늦은 응답이 코드 단계를 열지 않게 한다. */
    private var sendJob: Job? = null
    private var sendingTo: String? = null

    /** 이메일 수정 또는 미인증 보호자 인증("인증하기"). 같은 다이얼로그를 지금 이메일이 채워진 상태로 연다. */
    fun startEditGuardianEmail(guardian: Guardian) {
        resetCodeStep()
        _uiState.update { it.copy(guardianToEditEmail = guardian, emailEditError = "") }
    }

    fun cancelEditGuardianEmail() {
        if (_uiState.value.isSavingEmail) return
        resetCodeStep()
        _uiState.update { it.copy(guardianToEditEmail = null, emailEditError = "") }
    }

    /** 코드를 보낸 뒤 이메일을 바꾸면 코드 단계를 처음으로 되돌린다. */
    fun onGuardianEmailChanged(input: String) {
        val trimmed = input.trim()
        val sentTo = _uiState.value.codeSentTo
        val sendingOther = sendJob?.isActive == true && trimmed != sendingTo
        if ((sentTo != null && trimmed != sentTo) || sendingOther) resetCodeStep()
        _uiState.update { it.copy(emailEditError = "") }
    }

    /** 다이얼로그에 입력한 주소로 인증 코드를 보낸다. */
    fun sendGuardianCode(input: String) {
        val state = _uiState.value
        if (state.guardianToEditEmail == null || state.isSendingCode || state.resendRemainingSec > 0) return
        val email = input.trim()
        validateEmail(email, state.userEmail)?.let { message ->
            _uiState.update { it.copy(emailEditError = message) }
            return
        }
        sendingTo = email
        sendJob = viewModelScope.launch {
            _uiState.update { it.copy(isSendingCode = true, emailEditError = "") }
            sendGuardianCodeUseCase(email)
                .onSuccess { sent ->
                    if (!isActive) return@onSuccess
                    _uiState.update {
                        it.copy(
                            isSendingCode = false,
                            codeSentTo = email,
                            codeExpiresMin = (sent.expiresInSec / 60).coerceAtLeast(1),
                        )
                    }
                    startResendTimer(sent.resendAfterSec)
                }
                .onFailure { error ->
                    // 이메일 변경·다이얼로그 닫기로 취소된 요청은 안내하지 않는다.
                    if (error is CancellationException) return@onFailure
                    _uiState.update {
                        it.copy(isSendingCode = false, emailEditError = (error as? GuardianException)?.message ?: "인증 코드를 보내지 못했습니다.")
                    }
                }
        }
    }

    /** 빈 값·형식 오류·본인 이메일이면 안내 문구, 아니면 null. */
    private fun validateEmail(email: String, accountEmail: String): String? = when {
        // 이메일은 SOS 알림의 유일한 수단이라 비울 수 없다(서버도 ""를 400으로 거부).
        email.isEmpty() -> "이메일을 입력해주세요."
        !EmailValidator.isValid(email) -> "이메일 형식이 올바르지 않습니다."
        isSelfEmail(email, accountEmail) -> guardianErrorMessage(GuardianErrorKind.SelfEmail)
        else -> null
    }

    private fun resetCodeStep() {
        sendJob?.cancel()
        resendTimer?.cancel()
        _uiState.update { it.copy(codeSentTo = null, resendRemainingSec = 0, isSendingCode = false) }
    }

    private fun startResendTimer(seconds: Int) {
        resendTimer?.cancel()
        resendTimer = viewModelScope.launch {
            for (remaining in seconds downTo 1) {
                _uiState.update { it.copy(resendRemainingSec = remaining) }
                delay(1_000)
            }
            _uiState.update { it.copy(resendRemainingSec = 0) }
        }
    }

    /** 보호자 이메일 저장(같은 주소면 인증). 코드를 보낸 주소와 그 코드가 필요하다. */
    fun saveGuardianEmail(input: String, code: String) {
        val state = _uiState.value
        val guardian = state.guardianToEditEmail ?: return
        if (state.isSavingEmail) return
        val email = input.trim()
        validateEmail(email, state.userEmail)?.let { message ->
            _uiState.update { it.copy(emailEditError = message) }
            return
        }
        if (state.codeSentTo != email) {
            _uiState.update { it.copy(emailEditError = "인증 코드를 먼저 받아주세요.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingEmail = true, emailEditError = "") }
            updateGuardianEmailUseCase(guardian.guardianId, email, code.trim())
                .onSuccess { updated ->
                    resetCodeStep()
                    _uiState.update { s ->
                        s.copy(
                            guardians = s.guardians.map { if (it.guardianId == updated.guardianId) updated else it },
                            guardianToEditEmail = null,
                            isSavingEmail = false,
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(isSavingEmail = false, emailEditError = (error as? GuardianException)?.message ?: "이메일을 저장하지 못했습니다.")
                    }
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
