package com.aicane.app.domain.usecase.guardian

import com.aicane.app.domain.model.GuardianCodeSent
import com.aicane.app.domain.repository.GuardianRepository
import javax.inject.Inject

class SendGuardianCodeUseCase @Inject constructor(private val repository: GuardianRepository) {
    /** 보호자 이메일로 6자리 인증 코드를 보낸다. 등록·이메일 변경·기존 보호자 인증에 공통으로 쓴다. */
    suspend operator fun invoke(email: String): Result<GuardianCodeSent> = repository.sendCode(email)
}
