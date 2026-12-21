package com.aicane.app.domain.usecase.guardian

import com.aicane.app.domain.model.Guardian
import com.aicane.app.domain.repository.GuardianRepository
import javax.inject.Inject

class UpdateGuardianEmailUseCase @Inject constructor(private val repository: GuardianRepository) {
    /** 보호자 이메일 수정. 빈 값은 허용하지 않는다(서버가 400으로 거부). */
    suspend operator fun invoke(guardianId: String, email: String): Result<Guardian> =
        repository.updateGuardianEmail(guardianId, email)
}
