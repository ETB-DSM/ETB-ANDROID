package com.aicane.app.ble

import android.os.SystemClock
import android.util.Log
import com.aicane.app.domain.model.NavigationGuidance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "CaneDispatch"

/**
 * 길안내 계산 결과를 지팡이로 전송한다.
 *
 * - 어떤 명령을 보낼지는 [CaneCommandPolicy]가 정한다.
 * - 방향 명령은 CONFLATED 채널 하나로 받아, 최소 간격([CaneBleSpec.MIN_COMMAND_INTERVAL_MS]) 대기 중
 *   새 명령이 오면 최신 명령만 보낸다.
 * - STOP은 별도 채널로 우선 처리한다.
 * - 지팡이가 인증 완료(Ready) 상태가 아니면 명령을 폐기한다. 저장했다가 재전송하지 않는다.
 * - 백엔드 업로드와 독립적으로 동작한다.
 */
@Singleton
class CaneCommandDispatcher @Inject constructor(
    private val bleManager: CaneBleManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val policy = CaneCommandPolicy()

    private class Direction(val command: CaneCommand, val turnKey: String?)

    private val directionChannel = Channel<Direction>(Channel.CONFLATED)
    private val stopChannel = Channel<Unit>(Channel.CONFLATED)
    /** OCR · HIT 문자열. 방향 명령 · STOP보다 뒤에 보낸다. */
    private val controlChannel = Channel<String>(Channel.UNLIMITED)

    private val _failedControls = MutableSharedFlow<String>(extraBufferCapacity = 8)
    /** 쓰지 못한 제어 문자열 */
    val failedControls: SharedFlow<String> = _failedControls.asSharedFlow()

    private val _lastResult = MutableStateFlow<CommandResult?>(null)
    val lastResult: StateFlow<CommandResult?> = _lastResult.asStateFlow()

    /** 마지막 쓰기 시각 (sendLoop 전용) */
    private var lastWriteAt = 0L

    init {
        scope.launch { sendLoop() }
        // 연결이 끊기거나 인증이 풀리면 대기 중인 방향 명령을 버린다.
        scope.launch {
            bleManager.state.collect { state ->
                if (state !is CaneConnectionState.Ready) {
                    directionChannel.tryReceive()
                    while (controlChannel.tryReceive().isSuccess) Unit
                }
            }
        }
    }

    /**
     * 길안내 세션 진행 여부. false면 [onGuidance]를 무시한다.
     * 세션 종료 직후 아직 처리 중이던 위치 업데이트가 STOP 뒤에 방향 명령을 보내는 것을 막는다.
     * 아래 함수들은 [policy] 락 안에서 상태 확인 · 결정 · 채널 전송을 한 번에 처리해 순서를 보장한다.
     */
    private var sessionActive = false

    /** 새 길안내 시작(목적지 변경 포함). 정책을 초기화하고 이전 진동을 STOP으로 정리한다. */
    fun startSession() {
        _lastResult.value = null
        synchronized(policy) {
            policy.reset()
            sessionActive = true
            if (policy.claimStop()) enqueueStopLocked()
        }
    }

    fun onGuidance(guidance: NavigationGuidance) {
        synchronized(policy) {
            if (!sessionActive) return
            val command = policy.decide(guidance) ?: return
            if (command == CaneCommand.STOP) {
                // 도착: 이후 위치 업데이트는 무시한다.
                sessionActive = false
                enqueueStopLocked()
            } else {
                directionChannel.trySend(Direction(command, guidance.nextTurnKey))
            }
        }
    }

    /** 연결 중일 때만 보낸다. 앞서 넣은 STOP · 방향 명령 뒤에 나간다. */
    fun sendControl(text: String) {
        if (bleManager.isReady) controlChannel.trySend(text)
    }

    /**
     * 도착: 방향 안내만 끝낸다.
     * 간판 스캔 중이면 [sendStop]을 false로 줘서 뒤늦은 STOP이 스캔을 끊지 않게 한다.
     */
    fun finishGuidance(sendStop: Boolean) {
        synchronized(policy) {
            sessionActive = false
            directionChannel.tryReceive()
            if (sendStop && policy.claimStop()) enqueueStopLocked()
        }
    }

    /** 길안내 종료 · 서비스 종료. 직전 명령이 STOP이면 다시 보내지 않는다. */
    fun endSession() {
        synchronized(policy) {
            sessionActive = false
            if (policy.claimStop()) enqueueStopLocked()
        }
    }

    /**
     * STOP 이전에 쌓인 방향 명령은 여기서(=STOP을 넣는 시점에) 버린다.
     * 전송 루프에서 버리면 STOP 이후에 들어온 새 세션의 명령까지 지울 수 있다.
     */
    private fun enqueueStopLocked() {
        directionChannel.tryReceive()
        stopChannel.trySend(Unit)
    }

    private suspend fun sendLoop() {
        while (true) {
            // select는 앞 절을 우선하므로 STOP → 방향 → 제어 순서로 처리된다.
            val next: Any = select {
                stopChannel.onReceive { Direction(CaneCommand.STOP, null) }
                directionChannel.onReceive { it }
                controlChannel.onReceive { it }
            }

            if (next is String) {
                if (bleManager.isReady && bleManager.writeControl(next) !is WriteResult.Success) {
                    _failedControls.tryEmit(next)
                }
                continue
            }
            var direction = next as Direction

            val wait = CaneBleSpec.MIN_COMMAND_INTERVAL_MS - (SystemClock.elapsedRealtime() - lastWriteAt)
            if (wait > 0) delay(wait)

            // 대기 중 STOP이 오면 들고 있던 방향 명령(STOP 이전 것)은 버리고 STOP을 보낸다.
            // 방향 명령이 새로 오면 최신 명령으로 교체한다.
            // 들고 있는 명령이 STOP이면 그 뒤에 들어온 방향 명령은 다음 회차에 보낸다.
            if (direction.command != CaneCommand.STOP) {
                if (stopChannel.tryReceive().isSuccess) {
                    direction = Direction(CaneCommand.STOP, null)
                } else {
                    directionChannel.tryReceive().getOrNull()?.let { direction = it }
                }
            }

            if (!bleManager.isReady) {
                Log.d(TAG, "지팡이 미연결/미인증 → ${direction.command.wire} 폐기")
                continue
            }
            send(direction)
        }
    }

    private suspend fun send(direction: Direction) {
        val command = direction.command
        val write = bleManager.writeCommand(command)
        lastWriteAt = SystemClock.elapsedRealtime()

        var response: CaneResponse? = null
        if (write is WriteResult.Success) {
            var retries = 0
            do {
                delay(CaneBleSpec.COMMAND_READ_DELAY_MS)
                response = bleManager.readResponse()
            } while (response == CaneResponse.Sent && retries++ < CaneBleSpec.COMMAND_RESPONSE_RETRIES)
        }
        Log.d(TAG, "${command.wire} → write=$write response=$response")

        if (response == CaneResponse.Locked) bleManager.onAuthExpired()
        if (response == CaneResponse.Blocked) {
            synchronized(policy) { policy.forget(command, direction.turnKey) }
        }
        _lastResult.value = CommandResult(command, write, response, System.currentTimeMillis())
    }
}
