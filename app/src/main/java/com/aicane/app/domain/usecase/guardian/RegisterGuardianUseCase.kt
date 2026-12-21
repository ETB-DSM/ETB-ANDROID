package com.aicane.app.domain.usecase.guardian

import com.aicane.app.domain.model.Guardian
import com.aicane.app.domain.repository.GuardianRepository
import javax.inject.Inject

class RegisterGuardianUseCase @Inject constructor(private val repository: GuardianRepository) {
    /** SOS 알림은 이메일로만 보내므로 email은 필수다. */
    suspend operator fun invoke(name: String, email: String): Result<Guardian> =
        repository.registerGuardian(name, email)
}
