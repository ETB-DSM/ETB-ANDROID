package com.aicane.app.presentation.guardian

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aicane.app.domain.model.GuardianErrorKind
import com.aicane.app.domain.model.GuardianException
import com.aicane.app.domain.model.guardianErrorMessage
import com.aicane.app.domain.usecase.auth.CompleteOnboardingUseCase
import com.aicane.app.domain.usecase.auth.GetUserInfoUseCase
import com.aicane.app.domain.usecase.guardian.RegisterGuardianUseCase
import com.aicane.app.domain.usecase.guardian.SendGuardianCodeUseCase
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

sealed class GuardianEvent {
    object Registered : GuardianEvent()
}

@HiltViewModel
class GuardianViewModel @Inject constructor(
    private val sendGuardianCodeUseCase: SendGuardianCodeUseCase,
    private val registerGuardianUseCase: RegisterGuardianUseCase,
    private val completeOnboardingUseCase: CompleteOnboardingUseCase,
    getUserInfoUseCase: GetUserInfoUseCase,
) : ViewModel() {

    data class UiState(
        /** 등록 요청 중. */
        val isLoading: Boolean = false,
        /** 인증 코드 발송 요청 중. */
        val isSending: Boolean = false,
        val errorMessage: String = "",
        /** 로그인한 계정의 이메일. 본인 이메일 안내에 쓴다. */
        val accountEmail: String = "",
        /** 인증 코드를 보낸 이메일(앞뒤 공백 제거). null이면 아직 보내지 않았다. */
        val codeSentTo: String? = null,
        /** 코드 유효 시간(분). 안내 문구용. */
        val codeExpiresMin: Int = 5,
        /** 다시 받기까지 남은 초. 0이면 다시 받을 수 있다. */
        val resendRemainingSec: Int = 0,
    )

    private val _uiState = MutableStateFlow(UiState(accountEmail = getUserInfoUseCase().second))
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val _events = Channel<GuardianEvent>()
    val events: Flow<GuardianEvent> = _events.receiveAsFlow()

    private var resendTimer: Job? = null
    /** 진행 중인 코드 발송과 그 주소. 발송 중에 이메일을 바꾸면 취소해, 늦은 응답이 이전 주소로 코드 단계를 열지 않게 한다. */
    private var sendJob: Job? = null
    private var sendingTo: String? = null

    /** 온보딩 마지막 단계(등록 또는 건너뛰기)를 마치면 호출한다. */
    fun completeOnboarding() = completeOnboardingUseCase()

    /** 코드를 보낸 뒤 이메일을 바꾸면 코드 단계를 처음으로 되돌린다. */
    fun onEmailChanged(email: String) {
        val trimmed = email.trim()
        if (sendJob?.isActive == true && trimmed != sendingTo) {
            sendJob?.cancel()
            _uiState.update { it.copy(isSending = false) }
        }
        val sentTo = _uiState.value.codeSentTo
        if (sentTo != null && trimmed != sentTo) {
            resendTimer?.cancel()
            _uiState.update { it.copy(codeSentTo = null, resendRemainingSec = 0, errorMessage = "") }
        } else {
            clearError()
        }
    }

    /** 보호자 이메일로 인증 코드를 보낸다. 형식 검사는 화면에서 끝낸 뒤 호출한다. */
    fun sendCode(email: String) {
        val trimmed = email.trim()
        val state = _uiState.value
        if (state.isSending || state.resendRemainingSec > 0) return
        if (isSelfEmail(trimmed, state.accountEmail)) {
            _uiState.update { it.copy(errorMessage = guardianErrorMessage(GuardianErrorKind.SelfEmail)) }
            return
        }
        sendingTo = trimmed
        sendJob = viewModelScope.launch {
            _uiState.update { it.copy(isSending = true, errorMessage = "") }
            sendGuardianCodeUseCase(trimmed)
                .onSuccess { sent ->
                    if (!isActive) return@onSuccess
                    _uiState.update {
                        it.copy(
                            isSending = false,
                            codeSentTo = trimmed,
                            codeExpiresMin = (sent.expiresInSec / 60).coerceAtLeast(1),
                        )
                    }
                    startResendTimer(sent.resendAfterSec)
                }
                .onFailure { error ->
                    // 이메일을 바꿔 취소된 요청은 안내하지 않는다.
                    if (error is CancellationException) return@onFailure
                    _uiState.update {
                        it.copy(isSending = false, errorMessage = (error as? GuardianException)?.message ?: "인증 코드를 보내지 못했습니다.")
                    }
                }
        }
    }

    /** 이름·이메일·코드 모두 필수. 이메일은 코드를 보낸 주소여야 한다. */
    fun register(name: String, email: String, code: String) {
        val trimmedEmail = email.trim()
        if (_uiState.value.isLoading || _uiState.value.codeSentTo != trimmedEmail) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = "") }
            registerGuardianUseCase(name.trim(), trimmedEmail, code.trim())
                .onSuccess { _events.send(GuardianEvent.Registered) }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = (error as? GuardianException)?.message ?: "보호자 등록에 실패했습니다.")
                    }
                }
        }
    }

    fun clearError() = _uiState.update { it.copy(errorMessage = "") }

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
}
