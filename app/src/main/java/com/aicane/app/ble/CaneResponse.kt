package com.aicane.app.ble

/** Characteristic Read로 확인하는 임베디드의 마지막 처리 상태. */
sealed interface CaneResponse {
    /** 인증 필요 */
    data object Locked : CaneResponse
    /** 인증 완료 */
    data object Ready : CaneResponse
    /** 명령 처리 중 */
    data object Sent : CaneResponse
    /** 진동 출력 명령 실행 */
    data object Play : CaneResponse
    /** 장애물 또는 거리 측정 오류로 방향 안내 차단 */
    data object Blocked : CaneResponse
    /** 다른 진동 패턴 실행 중 */
    data object Busy : CaneResponse
    /** 진동모터 제어 불가 */
    data object NoMotor : CaneResponse
    /** 방향 안내 중지 요청 수신 */
    data object Stopped : CaneResponse
    /** 규격에 없는 값 */
    data class Unknown(val raw: String) : CaneResponse

    companion object {
        fun parse(raw: String): CaneResponse =
            when (val value = raw.trim { it.isWhitespace() || it == '\u0000' }) {
                "LOCKED"   -> Locked
                "READY"    -> Ready
                "SENT"     -> Sent
                "PLAY"     -> Play
                "BLOCKED"  -> Blocked
                "BUSY"     -> Busy
                "NO MOTOR" -> NoMotor
                "STOPPED"  -> Stopped
                else       -> Unknown(value)
            }
    }
}
