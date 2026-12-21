package com.aicane.app.domain.usecase.guardian

import com.aicane.app.domain.model.Guardian
import com.aicane.app.domain.repository.GuardianRepository
import javax.inject.Inject

class RegisterGuardianUseCase @Inject constructor(private val repository: GuardianRepository) {
    /** SOS 알림은 이메일로만 보내므로 email은 필수이고, 그 주소로 받은 인증 코드가 있어야 한다. */
    suspend operator fun invoke(name: String, email: String, code: String): Result<Guardian> =
        repository.registerGuardian(name, email, code)
}
