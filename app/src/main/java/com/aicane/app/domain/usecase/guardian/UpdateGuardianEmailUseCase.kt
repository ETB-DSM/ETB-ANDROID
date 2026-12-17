package com.aicane.app.domain.usecase.guardian

import com.aicane.app.domain.model.Guardian
import com.aicane.app.domain.repository.GuardianRepository
import javax.inject.Inject

class UpdateGuardianEmailUseCase @Inject constructor(private val repository: GuardianRepository) {
    /** email이 ""이면 이메일을 삭제한다(SOS 메일 알림 해제). */
    suspend operator fun invoke(guardianId: String, email: String): Result<Guardian> =
        repository.updateGuardianEmail(guardianId, email)
}
