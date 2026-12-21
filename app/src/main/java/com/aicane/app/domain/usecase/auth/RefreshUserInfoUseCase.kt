package com.aicane.app.domain.usecase.auth

import com.aicane.app.domain.repository.AuthRepository
import javax.inject.Inject

/** 서버에서 사용자 정보를 받아 로컬에 저장하고 (name, email)을 반환한다. */
class RefreshUserInfoUseCase @Inject constructor(
    private val authRepository: AuthRepository,
) {
    suspend operator fun invoke(): Result<Pair<String, String>> = authRepository.refreshUserInfo()
}
