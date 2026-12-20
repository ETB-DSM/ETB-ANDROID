package com.aicane.app.domain.usecase.auth

import com.aicane.app.domain.repository.AuthRepository
import javax.inject.Inject

/** 로그인한 계정의 사용자 ID. 로그아웃 상태면 null. */
class GetCurrentUserIdUseCase @Inject constructor(
    private val authRepository: AuthRepository,
) {
    operator fun invoke(): String? = authRepository.currentUserId()
}
