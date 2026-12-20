package com.aicane.app.data.repository

import com.aicane.app.data.remote.api.DestinationApi
import com.aicane.app.data.remote.dto.destination.CreateDestinationRequest
import com.aicane.app.data.remote.dto.destination.DestinationResponse
import com.aicane.app.domain.model.Destination
import com.aicane.app.domain.repository.DestinationRepository
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

internal const val MSG_NO_LOCATION = "장소 위치 정보가 없습니다. 검색에서 장소를 다시 선택해 주세요."

/** 목적지 저장 실패 원인을 사용자에게 보여줄 문구로 바꾼다. (원래 "HTTP 400" 같은 문구만 표시됐다) */
internal fun saveErrorMessage(error: Throwable): String = when (error) {
    is HttpException -> when (error.code()) {
        400 -> "입력값이 올바르지 않습니다. 이름·위치·인식 문구를 확인해 주세요. (400)"
        401 -> "로그인이 만료되었습니다. 다시 로그인해 주세요. (401)"
        in 500..599 -> "서버 오류로 저장하지 못했습니다. 잠시 후 다시 시도해 주세요. (${error.code()})"
        else -> "목적지 저장에 실패했습니다. (${error.code()})"
    }
    is IOException -> "네트워크 연결을 확인해 주세요."
    else -> "목적지 저장에 실패했습니다."
}

@Singleton
class DestinationRepositoryImpl @Inject constructor(
    private val destinationApi: DestinationApi,
) : DestinationRepository {
    override suspend fun getDestinations(): Result<List<Destination>> = runCatching {
        destinationApi.getDestinations().map { it.toDomain() }
    }

    override suspend fun createDestination(
        name: String,
        targetText: String,
        latitude: Double,
        longitude: Double,
        radius: Double,
    ): Result<Destination> {
        // 서버는 latitude/longitude가 0이면(값 없음) 400을 반환한다 → 요청 전에 막고 원인을 알려준다.
        if (latitude == 0.0 || longitude == 0.0) {
            return Result.failure(IllegalStateException(MSG_NO_LOCATION))
        }
        return runCatching {
            destinationApi.createDestination(
                CreateDestinationRequest(name, targetText, latitude, longitude, radius.toInt())
            ).toDomain()
        }.recoverCatching {
            if (it is CancellationException) throw it
            throw IllegalStateException(saveErrorMessage(it), it)
        }
    }

    override suspend fun deleteDestination(destinationId: String): Result<Unit> =
        runCatching { destinationApi.deleteDestination(destinationId) }

    private fun DestinationResponse.toDomain() =
        Destination(destinationId, name, targetText, latitude, longitude, radius)
}
