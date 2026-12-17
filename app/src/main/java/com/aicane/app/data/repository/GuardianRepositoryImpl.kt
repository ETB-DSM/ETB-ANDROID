package com.aicane.app.data.repository

import com.aicane.app.data.remote.api.GuardianApi
import com.aicane.app.data.remote.dto.guardian.GuardianResponse
import com.aicane.app.data.remote.dto.guardian.RegisterGuardianRequest
import com.aicane.app.data.remote.dto.guardian.UpdateGuardianRequest
import com.aicane.app.domain.model.Guardian
import com.aicane.app.domain.repository.GuardianRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GuardianRepositoryImpl @Inject constructor(
    private val guardianApi: GuardianApi,
) : GuardianRepository {

    override suspend fun registerGuardian(name: String, phone: String, email: String?): Result<Guardian> =
        runCatching {
            guardianApi.registerGuardian(RegisterGuardianRequest(name, phone, email)).toDomain()
        }

    override suspend fun getGuardians(): Result<List<Guardian>> = runCatching {
        guardianApi.getGuardians().map { it.toDomain() }
    }

    override suspend fun updateGuardianEmail(guardianId: String, email: String): Result<Guardian> =
        runCatching {
            guardianApi.updateGuardian(guardianId, UpdateGuardianRequest(email)).toDomain()
        }

    override suspend fun deleteGuardian(guardianId: String): Result<Unit> =
        runCatching { guardianApi.deleteGuardian(guardianId) }
}

private fun GuardianResponse.toDomain() = Guardian(guardianId, name, phone, email)
