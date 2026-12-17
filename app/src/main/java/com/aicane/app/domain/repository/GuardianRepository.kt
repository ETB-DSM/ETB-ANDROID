package com.aicane.app.domain.repository

import com.aicane.app.domain.model.Guardian

interface GuardianRepository {
    suspend fun registerGuardian(name: String, phone: String, email: String?): Result<Guardian>
    suspend fun getGuardians(): Result<List<Guardian>>
    /** email이 ""이면 삭제한다. */
    suspend fun updateGuardianEmail(guardianId: String, email: String): Result<Guardian>
    suspend fun deleteGuardian(guardianId: String): Result<Unit>
}
