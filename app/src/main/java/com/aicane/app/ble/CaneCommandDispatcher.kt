package com.aicane.app.ble

import android.os.SystemClock
import android.util.Log
import com.aicane.app.domain.model.NavigationGuidance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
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

    private val directionChannel = Channel<CaneCommand>(Channel.CONFLATED)
    private val stopChannel = Channel<Unit>(Channel.CONFLATED)

    private val _lastResult = MutableStateFlow<CommandResult?>(null)
    val lastResult: StateFlow<CommandResult?> = _lastResult.asStateFlow()

    /** 마지막 쓰기 시각 (sendLoop 전용) */
    private var lastWriteAt = 0L

    init {
        scope.launch { sendLoop() }
        // 연결이 끊기거나 인증이 풀리면 대기 중인 방향 명령을 버린다.
        scope.launch {
            bleManager.state.collect { state ->
                if (state !is CaneConnectionState.Ready) directionChannel.tryReceive()
            }
        }
    }

    /** 새 길안내 시작(목적지 변경 포함). 정책을 초기화하고 이전 진동을 STOP으로 정리한다. */
    fun startSession() {
        synchronized(policy) { policy.reset() }
        _lastResult.value = null
        directionChannel.tryReceive()
        requestStop()
    }

    fun onGuidance(guidance: NavigationGuidance) {
        val command = synchronized(policy) { policy.decide(guidance) } ?: return
        if (command == CaneCommand.STOP) {
            stopChannel.trySend(Unit)
        } else {
            directionChannel.trySend(command)
        }
    }

    /** 길안내 종료 · 도착 · 서비스 종료. 직전 명령이 STOP이면 다시 보내지 않는다. */
    fun endSession() {
        requestStop()
    }

    private fun requestStop() {
        if (synchronized(policy) { policy.claimStop() }) stopChannel.trySend(Unit)
    }

    private suspend fun sendLoop() {
        while (true) {
            // select는 앞 절을 우선하므로 STOP이 먼저 처리된다.
            var command = select {
                stopChannel.onReceive { CaneCommand.STOP }
                directionChannel.onReceive { it }
            }
            // STOP 이전에 쌓인 방향 명령은 의미가 없다.
            if (command == CaneCommand.STOP) directionChannel.tryReceive()

            val wait = CaneBleSpec.MIN_COMMAND_INTERVAL_MS - (SystemClock.elapsedRealtime() - lastWriteAt)
            if (wait > 0) delay(wait)

            // 대기 중 STOP이 오면 STOP 우선, 방향 명령이 새로 오면 최신 명령으로 교체.
            if (command != CaneCommand.STOP) {
                if (stopChannel.tryReceive().isSuccess) {
                    command = CaneCommand.STOP
                } else {
                    directionChannel.tryReceive().getOrNull()?.let { command = it }
                }
            }

            if (!bleManager.isReady) {
                Log.d(TAG, "지팡이 미연결/미인증 → ${command.wire} 폐기")
                continue
            }
            send(command)
        }
    }

    private suspend fun send(command: CaneCommand) {
        val write = bleManager.writeCommand(command)
        lastWriteAt = SystemClock.elapsedRealtime()

        val response = if (write is WriteResult.Success) {
            delay(CaneBleSpec.COMMAND_READ_DELAY_MS)
            bleManager.readResponse()
        } else {
            null
        }
        Log.d(TAG, "${command.wire} → write=$write response=$response")

        if (response == CaneResponse.Locked) bleManager.onAuthExpired()
        _lastResult.value = CommandResult(command, write, response, System.currentTimeMillis())
    }
}
