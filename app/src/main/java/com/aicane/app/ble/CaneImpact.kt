package com.aicane.app.ble

/** 충격 Characteristic([CaneBleSpec.IMPACT_CHARACTERISTIC_UUID]) 값. */
sealed interface CaneImpact {
    /** 충격 없음 */
    data object Idle : CaneImpact
    /** 연습 신호. 위치 조회 · 서버 전송 · 보호자 알림을 하지 않는다. */
    data class Test(val id: String) : CaneImpact
    /** 넘어짐 감지 */
    data class Fall(val id: String) : CaneImpact
    /** 인증 만료 */
    data object Locked : CaneImpact
    /** 규격에 없는 값 */
    data class Unknown(val raw: String) : CaneImpact

    /** 같은 ID의 이벤트는 한 번만 처리하기 위한 키. Test/Fall만 가진다. */
    val eventKey: String?
        get() = when (this) {
            is Test -> "TEST:$id"
            is Fall -> "FALL:$id"
            else -> null
        }

    companion object {
        private val EVENT = Regex("(TEST|FALL):([a-f0-9]{12})")

        fun parse(raw: String): CaneImpact {
            val value = raw.trim { it.isWhitespace() || it == '\u0000' }
            if (value == "IDLE") return Idle
            if (value == "LOCKED") return Locked
            val match = EVENT.matchEntire(value) ?: return Unknown(value)
            val id = match.groupValues[2]
            return if (match.groupValues[1] == "TEST") Test(id) else Fall(id)
        }
    }
}
