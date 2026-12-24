package com.aicane.app.ble

import java.util.UUID

/** 임베디드(AI-Cane, Raspberry Pi) BLE GATT 규격과 앱 측 타이밍 상수. */
object CaneBleSpec {
    const val DEVICE_NAME = "AI-Cane"
    val SERVICE_UUID: UUID = UUID.fromString("ac220001-b245-4530-9ca0-40b79f143002")
    val CHARACTERISTIC_UUID: UUID = UUID.fromString("ac220002-b245-4530-9ca0-40b79f143002")
    /** 충격(넘어짐) 상태. Notify 지원 여부는 properties로 판단한다. */
    val IMPACT_CHARACTERISTIC_UUID: UUID = UUID.fromString("ac220005-b245-4530-9ca0-40b79f143002")
    /** 간판 OCR 결과(UTF-8 JSON, 암호화 Read). 없으면 간판 확인 미지원 지팡이. */
    val OCR_CHARACTERISTIC_UUID: UUID = UUID.fromString("ac220004-b245-4530-9ca0-40b79f143002")
    /** Client Characteristic Configuration Descriptor */
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    const val MAX_PAYLOAD_BYTES = 20
    const val AUTH_CODE_LENGTH = 8

    const val SCAN_TIMEOUT_MS = 10_000L
    const val CONNECT_TIMEOUT_MS = 10_000L
    const val GATT_OP_TIMEOUT_MS = 3_000L

    /** Write 후 임베디드가 응답값을 갱신할 때까지 기다리는 시간. 임베디드 처리 시간 확인 후 조정. */
    const val AUTH_READ_DELAY_MS = 300L
    const val COMMAND_READ_DELAY_MS = 300L

    /** 저장한 PIN으로 자동 인증할 때 전송 오류 재시도. */
    const val AUTO_AUTH_ATTEMPTS = 3
    const val AUTO_AUTH_RETRY_MS = 1_000L

    /** 방향 명령 최소 전송 간격. */
    const val MIN_COMMAND_INTERVAL_MS = 450L

    /** 충격 Characteristic이 Notify를 지원하지 않을 때의 Read 폴링 간격. */
    const val IMPACT_POLL_INTERVAL_MS = 1_000L

    /** 스캔 중 OCR 결과 Read 간격. */
    const val OCR_POLL_INTERVAL_MS = 1_500L

    /** `SENT` 응답이 결과로 바뀌기를 기다리며 다시 읽는 최대 횟수. */
    const val COMMAND_RESPONSE_RETRIES = 3

    /** 예기치 않은 연결 끊김 시 재연결 대기 시간(회차별). */
    val RECONNECT_BACKOFF_MS: List<Long> = listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L)

    fun isValidAuthCode(code: String): Boolean =
        code.length == AUTH_CODE_LENGTH && code.all { it in '0'..'9' }
}
