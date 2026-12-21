package com.aicane.app.data.remote.api

import com.aicane.app.data.remote.dto.guardian.GuardianResponse
import com.aicane.app.data.remote.dto.guardian.RegisterGuardianRequest
import com.aicane.app.data.remote.dto.guardian.SendGuardianCodeRequest
import com.aicane.app.data.remote.dto.guardian.SendGuardianCodeResponse
import com.aicane.app.data.remote.dto.guardian.UpdateGuardianRequest
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path

interface GuardianApi {
    /** 보호자 이메일로 6자리 인증 코드를 보낸다. */
    @POST("api/v1/guardians/email-code")
    suspend fun sendCode(@Body request: SendGuardianCodeRequest): SendGuardianCodeResponse

    @POST("api/v1/guardians")
    suspend fun registerGuardian(@Body request: RegisterGuardianRequest): GuardianResponse

    @GET("api/v1/guardians")
    suspend fun getGuardians(): List<GuardianResponse>

    @PATCH("api/v1/guardians/{guardianId}")
    suspend fun updateGuardian(
        @Path("guardianId") guardianId: String,
        @Body request: UpdateGuardianRequest,
    ): GuardianResponse

    @DELETE("api/v1/guardians/{guardianId}")
    suspend fun deleteGuardian(@Path("guardianId") guardianId: String)
}
