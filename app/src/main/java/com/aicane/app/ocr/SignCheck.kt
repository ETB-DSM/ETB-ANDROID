package com.aicane.app.ocr

/** 화면에 보여 줄 간판 확인 상태. */
enum class SignState { Unavailable, Unsupported, Waiting, Scanning, Matched, NotFound, Interrupted }

sealed interface SignEffect {
    /** 지팡이 `ac220002`에 쓸 문자열 */
    data class Write(val command: String) : SignEffect
    /** 음성 안내 */
    data class Say(val message: String) : SignEffect
}

/**
 * 길안내 한 번 동안의 간판 확인 상태. Android에 의존하지 않고, 해야 할 일을 [SignEffect]로 돌려준다.
 * 스레드 안전하지 않으므로 한 스레드에서만 호출한다. 시간은 모두 단조 증가 ms.
 */
class SignCheck(target: String, private val newId: () -> String) {

    private val target = SignText.normalize(target)

    var state = if (SignText.isUsable(target)) SignState.Waiting else SignState.Unavailable
        private set

    val isScanning: Boolean get() = state == SignState.Scanning

    private var autoRequested = false
    private var id = ""
    private var requestedAt: Long? = null
    private var lastFixAt: Long? = null
    private var lastDistance = Double.MAX_VALUE
    private var lastSeq = 0
    private var streak = 0

    /** 유효성 검사를 통과한 위치만 넘긴다. */
    fun onFix(distanceM: Double, caneReady: Boolean, now: Long): List<SignEffect> {
        lastFixAt = now
        lastDistance = distanceM
        return when {
            isScanning && distanceM > EXIT_RADIUS_M -> interrupt("목적지에서 멀어져 간판 확인을 멈췄습니다.", true)
            state == SignState.Waiting && !autoRequested && distanceM <= ENTER_RADIUS_M && caneReady -> {
                autoRequested = true
                request(now) + SignEffect.Say("목적지 근처입니다. 간판을 확인합니다.")
            }
            else -> emptyList()
        }
    }

    fun onTick(now: Long): List<SignEffect> {
        if (!isScanning) return emptyList()
        if (now - (requestedAt ?: now) >= SCAN_TIMEOUT_MS) {
            state = SignState.NotFound
            return listOf(
                SignEffect.Write(COMMAND_OFF),
                SignEffect.Say("간판을 확인하지 못했습니다. 다시 시도할 수 있습니다."),
            )
        }
        return if (isFixStale(now)) interrupt("위치를 확인할 수 없어 간판 확인을 멈췄습니다.", true) else emptyList()
    }

    fun onResult(result: OcrResult, now: Long): List<SignEffect> {
        if (!isScanning || result.id != id) return emptyList()
        // 만료 · 오류는 같은 seq로 올 수 있으므로 중복 검사보다 먼저 초기화한다.
        if (result.state != "result") {
            streak = 0
            return emptyList()
        }
        if (result.seq == lastSeq) return emptyList()
        val matches = result.confidence >= MIN_CONFIDENCE &&
            !result.truncated &&
            SignText.normalize(result.text) == target
        streak = when {
            !matches -> 0
            streak > 0 && result.seq == lastSeq + 1 -> streak + 1
            else -> 1
        }
        lastSeq = result.seq
        if (streak < REQUIRED_MATCHES) return emptyList()
        state = SignState.Matched
        return listOf(
            SignEffect.Write("HIT:$id"),
            SignEffect.Say("목적지 간판과 같은 글자를 찾았습니다. 입구를 확인하세요."),
        )
    }

    /** 사용자의 '다시 확인'. 조건을 다시 확인하고 새 ID로 시작한다. */
    fun retry(caneReady: Boolean, now: Long): List<SignEffect> {
        if (state !in RETRYABLE) return emptyList()
        return when {
            !caneReady -> listOf(SignEffect.Say("지팡이가 연결되어 있지 않습니다."))
            isFixStale(now) -> listOf(SignEffect.Say("현재 위치를 확인할 수 없습니다."))
            lastDistance > ENTER_RADIUS_M -> listOf(SignEffect.Say("목적지 30미터 안에서 다시 시도해 주세요."))
            now - (requestedAt ?: -MIN_REQUEST_INTERVAL_MS) < MIN_REQUEST_INTERVAL_MS -> emptyList()
            else -> {
                autoRequested = true
                request(now) + SignEffect.Say("간판을 다시 확인합니다.")
            }
        }
    }

    /** 스캔 중이면 중단한다. [canWrite]가 false(연결 끊김)면 지팡이에 쓰지 않는다. */
    fun interrupt(reason: String, canWrite: Boolean): List<SignEffect> {
        if (!isScanning) return emptyList()
        state = SignState.Interrupted
        return buildList {
            if (canWrite) add(SignEffect.Write(COMMAND_OFF))
            if (reason.isNotEmpty()) add(SignEffect.Say(reason))
        }
    }

    /** 지팡이에 [command]를 쓰지 못했다. 지금 요청의 것만 처리한다. */
    fun onWriteFailed(command: String): List<SignEffect> = when {
        isScanning && command == "OCR:$id" ->
            interrupt("지팡이에 간판 확인 요청을 보내지 못했습니다.", canWrite = false)
        state == SignState.Matched && command == "HIT:$id" ->
            listOf(SignEffect.Say("지팡이에 진동 요청을 보내지 못했습니다."))
        else -> emptyList()
    }

    /** 지팡이에 OCR 결과 Characteristic이 없다. 길안내는 계속한다. */
    fun markUnsupported(): List<SignEffect> {
        if (state == SignState.Unavailable || state == SignState.Unsupported) return emptyList()
        state = SignState.Unsupported
        return listOf(SignEffect.Say("이 지팡이는 간판 확인을 지원하지 않습니다. 길안내는 계속합니다."))
    }

    private fun request(now: Long): List<SignEffect> {
        id = newId()
        requestedAt = now
        lastSeq = 0
        streak = 0
        state = SignState.Scanning
        return listOf(SignEffect.Write("OCR:$id"))
    }

    private fun isFixStale(now: Long): Boolean = lastFixAt.let { it == null || now - it > FIX_LOST_MS }

    companion object {
        const val ENTER_RADIUS_M = 30.0
        /** GPS 흔들림으로 스캔이 끊기지 않도록 진입 반경보다 넓게 둔다. */
        const val EXIT_RADIUS_M = 40.0
        private const val SCAN_TIMEOUT_MS = 30_000L
        private const val FIX_LOST_MS = 15_000L
        private const val MIN_REQUEST_INTERVAL_MS = 1_000L
        private const val MIN_CONFIDENCE = 0.80
        private const val REQUIRED_MATCHES = 2
        private const val COMMAND_OFF = "OCR_OFF"
        private val RETRYABLE = setOf(SignState.Waiting, SignState.NotFound, SignState.Interrupted)
    }
}
