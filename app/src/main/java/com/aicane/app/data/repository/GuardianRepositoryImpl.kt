package com.aicane.app.data.repository

import com.aicane.app.data.remote.api.GuardianApi
import com.aicane.app.data.remote.dto.guardian.GuardianResponse
import com.aicane.app.data.remote.dto.guardian.RegisterGuardianRequest
import com.aicane.app.data.remote.dto.guardian.SendGuardianCodeRequest
import com.aicane.app.data.remote.dto.guardian.UpdateGuardianRequest
import com.aicane.app.domain.model.Guardian
import com.aicane.app.domain.model.GuardianCodeSent
import com.aicane.app.domain.model.GuardianErrorKind
import com.aicane.app.domain.model.GuardianException
import com.aicane.app.domain.repository.GuardianRepository
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import retrofit2.HttpException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 서버 에러(상태 코드와 본문의 errorCode)를 보호자 실패 이유로 바꾼다. 본문이 없거나 깨져도 상태 코드로 판단한다.
 * 429는 본문과 관계없이 [GuardianErrorKind.TooManyRequests].
 */
internal fun parseGuardianError(status: Int, body: String?): GuardianErrorKind {
    if (status == 429) return GuardianErrorKind.TooManyRequests
    val code = body?.let {
        runCatching { Json.parseToJsonElement(it).jsonObject["errorCode"]?.jsonPrimitive?.contentOrNull }.getOrNull()
    }
    return when (code) {
        "GUARDIAN_EMAIL_IS_SELF"   -> GuardianErrorKind.SelfEmail
        "INVALID_VERIFY_CODE"      -> GuardianErrorKind.InvalidCode
        "GUARDIAN_EMAIL_DUPLICATE" -> GuardianErrorKind.Duplicate
        "GUARDIAN_LIMIT_EXCEEDED"  -> GuardianErrorKind.LimitExceeded
        "TOO_MANY_REQUESTS"        -> GuardianErrorKind.TooManyRequests
        else                       -> GuardianErrorKind.Other
    }
}

/** 이유를 알 수 있는 HTTP 실패만 [GuardianException]으로 바꾸고, 나머지는 그대로 둔다. */
private fun Throwable.toGuardianFailure(): Throwable {
    if (this !is HttpException) return this
    val kind = parseGuardianError(code(), runCatching { response()?.errorBody()?.string() }.getOrNull())
    return if (kind == GuardianErrorKind.Other) this else GuardianException(kind)
}

private inline fun <T> guardianCall(block: () -> T): Result<T> =
    runCatching(block).fold(
        onSuccess = { Result.success(it) },
        onFailure = { Result.failure(it.toGuardianFailure()) },
    )

@Singleton
class GuardianRepositoryImpl @Inject constructor(
    private val guardianApi: GuardianApi,
) : GuardianRepository {

    override suspend fun sendCode(email: String): Result<GuardianCodeSent> = guardianCall {
        val res = guardianApi.sendCode(SendGuardianCodeRequest(email))
        GuardianCodeSent(expiresInSec = res.expiresInSec, resendAfterSec = res.resendAfterSec)
    }

    override suspend fun registerGuardian(name: String, email: String, code: String): Result<Guardian> =
        guardianCall {
            guardianApi.registerGuardian(RegisterGuardianRequest(name, email, code)).toDomain()
        }

    override suspend fun getGuardians(): Result<List<Guardian>> = runCatching {
        guardianApi.getGuardians().map { it.toDomain() }
    }

    override suspend fun updateGuardianEmail(guardianId: String, email: String, code: String): Result<Guardian> =
        guardianCall {
            guardianApi.updateGuardian(guardianId, UpdateGuardianRequest(email, code)).toDomain()
        }

    override suspend fun deleteGuardian(guardianId: String): Result<Unit> =
        runCatching { guardianApi.deleteGuardian(guardianId) }
}

private fun GuardianResponse.toDomain() = Guardian(guardianId, name, email, emailVerified)
