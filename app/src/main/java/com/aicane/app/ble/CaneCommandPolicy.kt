package com.aicane.app.ble

import com.aicane.app.domain.model.NavigationAction
import com.aicane.app.domain.model.NavigationGuidance

/**
 * 길안내 계산 결과를 지팡이로 보낼 명령으로 바꾸는 순수 로직.
 *
 * - 같은 회전 지점([NavigationGuidance.nextTurnKey])에서는 준비(PREP) → 회전(TURN) 순으로 각 1회만 보낸다.
 *   GPS 흔들림으로 20m · 5m 경계를 넘나들어도 반복 · 역행하지 않는다.
 * - STRAIGHT는 출발 직후와 회전 명령 직후에 1회만 보낸다 (평상시 보행 중 진동 없음).
 * - REROUTE는 보내지 않는다.
 *
 * [decide]와 [claimStop]은 결정과 동시에 "보냈음"으로 기록한다.
 * 연결이 끊겨 실제 전송이 안 되더라도 재전송하지 않는다는 요구사항과 일치한다.
 * 스레드 안전하지 않으므로 호출 측에서 동기화한다.
 */
class CaneCommandPolicy {

    private enum class Stage { PREP, TURN }

    private val sentForTurn = mutableMapOf<String, Stage>()
    private var lastSent: CaneCommand? = null
    /** 이번 세션에서 첫 안내를 이미 판단했는지 */
    private var departed = false

    /** @return 보낼 명령, 보내지 않으면 null */
    fun decide(guidance: NavigationGuidance): CaneCommand? {
        val command = when (guidance.action) {
            NavigationAction.STRAIGHT -> {
                val departure = !departed
                departed = true
                if (!departure && lastSent != CaneCommand.LEFT && lastSent != CaneCommand.RIGHT) return null
                lastSent = CaneCommand.STRAIGHT
                return CaneCommand.STRAIGHT
            }
            NavigationAction.ARRIVED       -> return if (claimStop()) CaneCommand.STOP else null
            NavigationAction.REROUTE       -> return null
            NavigationAction.PREPARE_LEFT  -> CaneCommand.PREP_LEFT
            NavigationAction.PREPARE_RIGHT -> CaneCommand.PREP_RIGHT
            NavigationAction.LEFT          -> CaneCommand.LEFT
            NavigationAction.RIGHT         -> CaneCommand.RIGHT
        }
        departed = true
        val stage = if (command == CaneCommand.PREP_LEFT || command == CaneCommand.PREP_RIGHT) Stage.PREP else Stage.TURN

        val key = guidance.nextTurnKey
        if (key == null) {
            // 회전 지점을 식별할 수 없으면 직전 명령과 같을 때만 생략한다.
            if (lastSent == command) return null
        } else {
            val previous = sentForTurn[key]
            if (previous != null && previous >= stage) return null
            sentForTurn[key] = stage
        }
        lastSent = command
        return command
    }

    /** 지팡이가 차단한 회전 명령은 보내지 않은 것으로 되돌려, 다음 위치에서 다시 판단한다. */
    fun forget(command: CaneCommand, key: String?) {
        if (command == CaneCommand.STRAIGHT || command == CaneCommand.STOP) return
        if (key != null) sentForTurn.remove(key)
        if (lastSent == command) lastSent = null
    }

    /** STOP을 보내야 하면 true. 직전 명령이 이미 STOP이면 false (멱등). */
    fun claimStop(): Boolean {
        if (lastSent == CaneCommand.STOP) return false
        lastSent = CaneCommand.STOP
        return true
    }

    fun reset() {
        sentForTurn.clear()
        lastSent = null
        departed = false
    }
}
