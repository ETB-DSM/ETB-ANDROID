package com.aicane.app.domain.usecase.auth

import com.aicane.app.domain.repository.AuthRepository
import javax.inject.Inject

/** 현재 계정의 온보딩(지팡이 연결·보호자 등록 단계)을 끝난 것으로 표시한다. */
class CompleteOnboardingUseCase @Inject constructor(
    private val authRepository: AuthRepository,
) {
    operator fun invoke() = authRepository.completeOnboarding()
}
