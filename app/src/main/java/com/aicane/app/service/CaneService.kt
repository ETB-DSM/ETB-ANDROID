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
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.compose.runtime.snapshotFlow
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.aicane.app.CaneSos
import com.aicane.app.ble.CaneBleManager
import com.aicane.app.ble.CaneConnectionState
import com.aicane.app.sosPromptText
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private const val MSG_LINK_LOST = "지팡이 연결이 끊겼습니다. 진동 안내와 지팡이 충격 알림을 받을 수 없습니다."

/**
 * 지팡이를 사용하는 동안 화면 상태와 무관하게 충격 SOS를 받고 연결 해제를 알린다.
 * 길안내([NavigationService])와 수명이 다르다. 사용자가 연결을 해제하거나 재연결을 포기하면 종료한다.
 */
@AndroidEntryPoint
class CaneService : Service() {

    @Inject lateinit var sos: CaneSos
    @Inject lateinit var ble: CaneBleManager
    @Inject lateinit var announcer: Announcer

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wakeLock: PowerManager.WakeLock? = null
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }

    override fun onCreate() {
        super.onCreate()
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL_STATUS, "지팡이 연결", NotificationManager.IMPORTANCE_LOW)
        )
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERT, "SOS · 연결 끊김", NotificationManager.IMPORTANCE_HIGH)
        )
        startForegroundCompat()
        // 화면이 꺼져도 20초 카운트다운과 재연결 대기가 밀리지 않게 한다.
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "aicane:cane")
            .apply { acquire() }
        scope.launch { sos.monitor() }
        scope.launch { watchConnection() }
        scope.launch { watchAlert() }
        scope.launch {
            combine(ble.state, snapshotFlow { sos.alert }) { state, alert ->
                (state is CaneConnectionState.Idle || state is CaneConnectionState.Failed) && alert.isEmpty()
            }.collect { finished -> if (finished) stopSelf() }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundCompat()
        when (intent?.action) {
            ACTION_DISMISS -> sos.dismiss(intent.getStringExtra(EXTRA_EVENT).orEmpty())
            ACTION_CONFIRM -> if (intent.getStringExtra(EXTRA_EVENT) == sos.alert) sos.confirm()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        wakeLock?.takeIf { it.isHeld }?.release()
        notifications.cancel(ID_ALERT)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private suspend fun watchConnection() {
        var connected = false
        ble.state.collect { state ->
            when (state) {
                is CaneConnectionState.Ready -> {
                    connected = true
                    notifications.cancel(ID_LINK)
                }
                is CaneConnectionState.Reconnecting, is CaneConnectionState.Failed -> if (connected) {
                    connected = false
                    announcer.speak(MSG_LINK_LOST)
                    notifications.notify(ID_LINK, alertBuilder("지팡이 연결 끊김", MSG_LINK_LOST).build())
                }
                else -> Unit
            }
        }
    }

    /** 충격 알림을 잠금 화면에도 띄우고, 거기서 취소 · 전송할 수 있게 한다. */
    private suspend fun watchAlert() {
        var shown = ""
        var announced = ""
        snapshotFlow { listOf(sos.alert, sos.seconds, sos.busy, sos.result) }
            .distinctUntilChanged()
            .collect {
                if (sos.alert.isEmpty()) {
                    notifications.cancel(ID_ALERT)
                    shown = ""
                    return@collect
                }
                if (sos.alert != shown) {
                    // 새 충격이면 이전 알림을 지워 소리 · 진동이 다시 울리게 한다 (setOnlyAlertOnce).
                    notifications.cancel(ID_ALERT)
                    shown = sos.alert
                    announced = ""
                }
                val test = sos.alert.startsWith("TEST:")
                val text = when {
                    sos.busy -> "위치를 확인하고 서버에 기록하는 중입니다."
                    sos.result.isNotEmpty() -> sos.result
                    else -> sosPromptText(test, sos.seconds)
                }
                val builder = alertBuilder(if (test) "SOS 수신 테스트" else "지팡이 충격 감지", text)
                    .setCategory(NotificationCompat.CATEGORY_ALARM)
                    .setOngoing(true)
                when {
                    sos.busy -> Unit
                    sos.result.isNotEmpty() -> builder.addAction(0, "닫기", action(ACTION_DISMISS, sos.alert))
                    else -> builder
                        .addAction(0, "괜찮아요", action(ACTION_DISMISS, sos.alert))
                        .addAction(0, if (test) "테스트 확인" else "SOS 보내기", action(ACTION_CONFIRM, sos.alert))
                }
                notifications.notify(ID_ALERT, builder.build())
                if (sos.result.isNotEmpty() && sos.result != announced) {
                    announced = sos.result
                    announcer.speak(sos.result)
                }
            }
    }

    private fun alertBuilder(title: String, text: String) = NotificationCompat.Builder(this, CHANNEL_ALERT)
        .setSmallIcon(android.R.drawable.ic_dialog_alert)
        .setContentTitle(title)
        .setContentText(text)
        .setStyle(NotificationCompat.BigTextStyle().bigText(text))
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setOnlyAlertOnce(true)

    /** 요청 코드에 이벤트를 넣어, 이전 알림의 버튼이 새 이벤트 값으로 바뀌지 않게 한다. */
    private fun action(name: String, event: String): PendingIntent = PendingIntent.getService(
        this, (name + event).hashCode(),
        Intent(this, CaneService::class.java).setAction(name).putExtra(EXTRA_EVENT, event),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun startForegroundCompat() {
        var type = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            // 잠금 상태에서 SOS 위치를 얻으려면 location 타입이 필요하다.
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            }
        }
        val notification = NotificationCompat.Builder(this, CHANNEL_STATUS)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("지팡이 연결 중 · 충격 알림 대기")
            .setOngoing(true)
            .build()
        ServiceCompat.startForeground(this, ID_STATUS, notification, type)
    }

    companion object {
        private const val CHANNEL_STATUS = "cane_status"
        private const val CHANNEL_ALERT = "cane_alert"
        private const val ID_STATUS = 2001
        private const val ID_ALERT = 2002
        private const val ID_LINK = 2003
        private const val ACTION_DISMISS = "com.aicane.app.SOS_DISMISS"
        private const val EXTRA_EVENT = "event"
        private const val ACTION_CONFIRM = "com.aicane.app.SOS_CONFIRM"

        fun start(context: Context) {
            context.startForegroundService(Intent(context, CaneService::class.java))
        }
    }
}
