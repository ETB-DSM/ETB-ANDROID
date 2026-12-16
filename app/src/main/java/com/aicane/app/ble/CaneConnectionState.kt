package com.aicane.app.ble

/** 스캔으로 발견한 지팡이. */
data class ScannedCane(
    val name: String,
    val address: String,
    val rssi: Int,
) {
    /** 화면 표시용 주소 끝 5자리 (예: "3A:9F"). */
    val shortAddress: String get() = address.takeLast(5)
}

/** 지팡이 BLE 연결 · 인증 상태. 권한 · 블루투스 OFF는 UI 전제조건이므로 여기 포함하지 않는다. */
sealed interface CaneConnectionState {
    data object Idle : CaneConnectionState
    data object Scanning : CaneConnectionState
    /** 연결 + 서비스 탐색 중 */
    data class Connecting(val device: ScannedCane) : CaneConnectionState
    data class AwaitingAuth(val device: ScannedCane, val reason: AuthReason) : CaneConnectionState
    data class Authenticating(val device: ScannedCane) : CaneConnectionState
    data class Ready(val device: ScannedCane) : CaneConnectionState
    data class Reconnecting(val device: ScannedCane, val attempt: Int) : CaneConnectionState
    data class Failed(val reason: FailReason, val device: ScannedCane?) : CaneConnectionState
}

enum class AuthReason { FIRST, WRONG_CODE, EXPIRED, RECONNECTED }

enum class FailReason { SERVICE_NOT_FOUND, CONNECT_FAILED, RECONNECT_GAVE_UP }

/** BLE 쓰기 자체의 성공 여부. 지팡이의 실제 처리 결과는 [CaneResponse]로 별도 확인한다. */
sealed interface WriteResult {
    data object Success : WriteResult
    /** @property status GATT status. 연결 없음 · 시작 실패 · 타임아웃이면 null */
    data class Failure(val status: Int?) : WriteResult
}

enum class AuthResult { SUCCESS, WRONG_CODE, NOT_CONNECTED, ERROR }

/** 길안내 명령 1회 전송 결과. 쓰기 성공([write])과 지팡이 처리 결과([response])를 구분한다. */
data class CommandResult(
    val command: CaneCommand,
    val write: WriteResult,
    /** 쓰기 실패 또는 Read 실패 시 null */
    val response: CaneResponse?,
    val at: Long,
)
