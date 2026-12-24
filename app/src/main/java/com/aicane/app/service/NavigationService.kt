package com.aicane.app.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.aicane.app.ble.BlePermissions
import com.aicane.app.ble.CaneBleManager
import com.aicane.app.ble.CaneBleSpec
import com.aicane.app.ble.CaneCommandDispatcher
import com.aicane.app.domain.model.NavigationAction
import com.aicane.app.domain.model.NavigationInstruction
import com.aicane.app.domain.model.TurnType
import com.aicane.app.domain.usecase.navigation.FetchRouteUseCase
import com.aicane.app.domain.usecase.navigation.UpdateSessionStatusUseCase
import com.aicane.app.navigation.ActionCalculator
import com.aicane.app.navigation.ActionUploader
import com.aicane.app.navigation.LocationCollector
import com.aicane.app.navigation.LocationQuality
import com.aicane.app.navigation.NavigationConfig
import com.aicane.app.navigation.NavigationStateHolder
import com.aicane.app.ocr.OcrResult
import com.aicane.app.ocr.SignCheck
import com.aicane.app.ocr.SignEffect
import com.google.android.gms.location.LocationCallback
import dagger.hilt.android.AndroidEntryPoint
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 길안내 · 간판 확인. GPS 도착 후에도 사용자가 종료할 때까지 위치 · BLE · 간판 확인을 유지한다.
 * 모든 상태는 메인 스레드에서만 다룬다.
 */
@AndroidEntryPoint
class NavigationService : Service() {

    @Inject lateinit var locationCollector: LocationCollector
    @Inject lateinit var actionCalculator: ActionCalculator
    @Inject lateinit var actionUploader: ActionUploader
    @Inject lateinit var fetchRouteUseCase: FetchRouteUseCase
    @Inject lateinit var updateStatusUseCase: UpdateSessionStatusUseCase
    @Inject lateinit var stateHolder: NavigationStateHolder
    @Inject lateinit var config: NavigationConfig
    @Inject lateinit var caneCommandDispatcher: CaneCommandDispatcher
    @Inject lateinit var ble: CaneBleManager
    @Inject lateinit var announcer: Announcer

    /** 길안내 1회분. 목적지가 바뀌면 새로 만든다. */
    private var sessionScope: CoroutineScope? = null
    private var signCheck: SignCheck? = null
    private var locationCallback: LocationCallback? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var arrived = false
    /** 서버 상태 보고는 서비스가 끝나도 마저 보낸다. */
    private val reportScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var isRerouting = false
    private var lastRerouteAt = 0L
    private var lastRerouteLat = 0.0
    private var lastRerouteLng = 0.0

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "길안내", NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_RETRY -> {
                val check = signCheck
                if (check == null) stopSelf() else apply(check.retry(ble.isReady, now()))
            }
            ACTION_STOP -> {
                val sessionId = config.sessionId
                if (!arrived && sessionId.isNotEmpty()) {
                    reportScope.launch { updateStatusUseCase(sessionId, "canceled") }
                }
                stateHolder.stoppedByUser.tryEmit(Unit)
                stopSelf()
            }
            else -> {
                startForegroundCompat()
                // 프로세스가 재시작되면 설정이 비어 있다. 0,0 좌표로 안내하지 않는다.
                if (config.sessionId.isEmpty()) stopSelf() else startSession()
            }
        }
        return START_NOT_STICKY
    }

    private fun startSession() {
        endSession("목적지가 바뀌어 간판 확인을 멈췄습니다.")
        arrived = false
        actionCalculator.reset()
        caneCommandDispatcher.startSession() // 목적지 변경 대응: 이전 진동을 STOP으로 정리
        signCheck = SignCheck(config.targetText) { UUID.randomUUID().toString().take(8) }
        publishSignState()
        if (wakeLock == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "aicane:navigation")
                .apply { acquire() }
        }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        sessionScope = scope
        locationCallback = locationCollector.startUpdates(::onLocation)
        scope.launch {
            ble.state.collect {
                if (!ble.isReady) signCheck?.let { apply(it.interrupt("", canWrite = false)) }
            }
        }
        scope.launch {
            caneCommandDispatcher.failedControls.collect { command ->
                signCheck?.let { apply(it.onWriteFailed(command)) }
            }
        }
        scope.launch {
            while (true) {
                delay(1_000L)
                val check = signCheck ?: continue
                if (!hasLocationPermission()) {
                    apply(check.interrupt("위치 권한이 해제되어 간판 확인을 멈췄습니다.", canWrite = true))
                }
                apply(check.onTick(now()))
            }
        }
        scope.launch {
            while (true) {
                delay(CaneBleSpec.OCR_POLL_INTERVAL_MS)
                if (signCheck?.isScanning != true) continue
                val result = ble.readOcr()?.let(OcrResult::parse) ?: continue
                signCheck?.let { apply(it.onResult(result, now())) }
            }
        }
    }

    private fun onLocation(location: Location) {
        val scope = sessionScope ?: return
        val ageMs = (SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos) / 1_000_000
        if (!LocationQuality.isValid(ageMs, location.accuracy.takeIf { location.hasAccuracy() })) return

        if (!arrived) guide(scope, location)

        val check = signCheck ?: return
        val distance = actionCalculator.haversine(
            location.latitude, location.longitude, config.destinationLat, config.destinationLng,
        )
        if (ble.isReady && !ble.supportsOcr && distance <= SignCheck.ENTER_RADIUS_M) {
            apply(check.markUnsupported())
        }
        apply(check.onFix(distance, ble.isReady, now()))
    }

    private fun guide(scope: CoroutineScope, location: Location) {
        val guidance = actionCalculator.calculate(
            lat          = location.latitude,
            lng          = location.longitude,
            steps        = config.steps,
            destLat      = config.destinationLat,
            destLng      = config.destinationLng,
            destRadius   = config.destinationRadius,
        )
        val instruction = NavigationInstruction(
            sessionId          = config.sessionId,
            action             = guidance.action,
            distanceMeters     = guidance.distanceToDest,
            message            = guidance.action.toKoreanMessage(guidance.distanceToNextTurn, guidance.nextTurnType),
            nextTurnType       = guidance.nextTurnType,
            distanceToNextTurn = guidance.distanceToNextTurn,
        )
        stateHolder.currentInstruction.value = instruction

        if (guidance.action == NavigationAction.ARRIVED) {
            arrived = true
            // 간판 확인보다 먼저 STOP을 큐에 넣는다. 이미 스캔 중이면 STOP을 보내지 않는다.
            caneCommandDispatcher.finishGuidance(sendStop = signCheck?.isScanning != true)
        } else {
            // 지팡이 전송은 백엔드 업로드(네트워크 재시도 포함)를 기다리지 않도록 먼저 넘긴다.
            caneCommandDispatcher.onGuidance(guidance)
        }
        scope.launch { actionUploader.upload(instruction) }
        if (guidance.action == NavigationAction.ARRIVED) {
            reportScope.launch { updateStatusUseCase(instruction.sessionId, "arrived") }
        }
        if (guidance.action == NavigationAction.REROUTE) {
            scope.launch { handleReroute(location.latitude, location.longitude) }
        }
    }

    private fun apply(effects: List<SignEffect>) {
        effects.forEach { effect ->
            when (effect) {
                is SignEffect.Write -> caneCommandDispatcher.sendControl(effect.command)
                is SignEffect.Say -> announcer.speak(effect.message)
            }
        }
        publishSignState()
    }

    private fun publishSignState() {
        stateHolder.signState.value = signCheck?.state
    }

    private suspend fun handleReroute(lat: Double, lng: Double) {
        if (isRerouting) return

        // 제자리에서 매 위치 업데이트마다 재탐색하는 폭주 방지:
        // 직전 재탐색 이후 20m 이상 이동했거나 10초가 지났을 때만 재요청한다.
        val now        = System.currentTimeMillis()
        val movedFar   = actionCalculator.haversine(lat, lng, lastRerouteLat, lastRerouteLng) > 20.0
        val cooledDown = now - lastRerouteAt > 10_000L
        if (!movedFar && !cooledDown) return

        isRerouting = true
        try {
            fetchRouteUseCase(lat, lng, config.destinationLat, config.destinationLng)
                .onSuccess { newSteps ->
                    config.steps   = newSteps
                    lastRerouteAt  = now
                    lastRerouteLat = lat
                    lastRerouteLng = lng
                }
        } finally {
            isRerouting = false
        }
    }

    /** 위치 · OCR 읽기 · 재시도를 멈추고 스캔 중이면 OCR_OFF를 보낸다. */
    private fun endSession(reason: String) {
        locationCallback?.let { locationCollector.stopUpdates(it) }
        locationCallback = null
        sessionScope?.cancel()
        sessionScope = null
        signCheck?.let { apply(it.interrupt(reason, canWrite = ble.isReady)) }
        signCheck = null
    }

    override fun onDestroy() {
        endSession("")
        caneCommandDispatcher.endSession() // 취소 · 시스템 종료 모두 STOP (중복이면 생략)
        config.sessionId = ""
        stateHolder.reset()
        wakeLock?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun now() = SystemClock.elapsedRealtime()

    private fun hasLocationPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * 위치 + (BLUETOOTH_CONNECT 권한이 있으면) 연결된 기기 타입으로 foreground 시작.
     * Android 14+에서 권한 없이 connectedDevice 타입을 쓰면 SecurityException이 나므로 명시적으로 고른다.
     */
    private fun startForegroundCompat() {
        var type = 0 // API 28 이하는 타입 없음
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            type = ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            if (BlePermissions.hasConnect(this)) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)
    }

    private fun buildNotification() = NotificationCompat.Builder(this, CHANNEL_ID)
        .setContentTitle("길안내 진행 중")
        .setSmallIcon(android.R.drawable.ic_menu_directions)
        .setOngoing(true)
        .addAction(
            0, "안내 종료",
            PendingIntent.getService(
                this, 0, Intent(this, NavigationService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        .build()

    companion object {
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "navigation_channel"
        private const val ACTION_RETRY = "com.aicane.app.SIGN_RETRY"
        private const val ACTION_STOP = "com.aicane.app.NAVIGATION_STOP"

        fun retrySignCheck(context: Context) {
            context.startService(Intent(context, NavigationService::class.java).setAction(ACTION_RETRY))
        }
    }
}

private fun NavigationAction.toKoreanMessage(distanceToNextTurn: Double?, nextTurnType: TurnType?): String = when (this) {
    NavigationAction.STRAIGHT      ->
        if (distanceToNextTurn != null && nextTurnType != null) {
            "${distanceToNextTurn.toInt()}m 후 ${nextTurnType.toKorean()}"
        } else {
            "직진"
        }
    NavigationAction.PREPARE_LEFT  -> "${distanceToNextTurn?.toInt() ?: 0}m 앞 좌회전"
    NavigationAction.LEFT          -> "좌회전"
    NavigationAction.PREPARE_RIGHT -> "${distanceToNextTurn?.toInt() ?: 0}m 앞 우회전"
    NavigationAction.RIGHT         -> "우회전"
    NavigationAction.ARRIVED       -> "목적지 도착"
    NavigationAction.REROUTE       -> "경로 재탐색 중"
}

private fun TurnType.toKorean(): String = when (this) {
    TurnType.LEFT  -> "좌회전"
    TurnType.RIGHT -> "우회전"
    TurnType.STRAIGHT -> "직진"
}
