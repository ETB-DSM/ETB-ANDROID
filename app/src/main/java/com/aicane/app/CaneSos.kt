package com.aicane.app

import android.content.Context
import android.content.Intent
import android.location.Location
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.aicane.app.ble.CaneBleManager
import com.aicane.app.ble.CaneBleSpec
import com.aicane.app.ble.CaneConnectionState
import com.aicane.app.ble.CaneImpact
import com.aicane.app.data.remote.interceptor.RetryInterceptor
import com.aicane.app.di.qualifier.AppClient
import com.aicane.app.domain.model.Guardian
import com.aicane.app.domain.usecase.auth.GetCurrentUserIdUseCase
import com.aicane.app.domain.usecase.guardian.GetGuardiansUseCase
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.http.*

@Serializable
data class SosBody(val eventType: String, val latitude: Double, val longitude: Double)

/** 팝업이 뜬 시점의 계정과 지금 계정이 같은지. 로그아웃 상태(null)는 같지 않은 것으로 본다. */
internal fun sameAccount(atAlert: String?, now: String?): Boolean = atAlert != null && atAlert == now

interface SosApi {
    @POST("api/v1/sos")
    suspend fun record(@Body body: SosBody): retrofit2.Response<okhttp3.ResponseBody>
}

val LocalCaneSos = staticCompositionLocalOf<CaneSos> { error("Missing SOS controller") }

@Composable
fun SosOptions() {
    val sos = LocalCaneSos.current
    Text(if (sos.available) "충격 알림 연결됨 · 앱 화면이 열려 있을 때만 감지" else "충격 알림 연결 확인 필요")
    Row {
        Switch(checked = sos.armed, enabled = sos.available,
            onCheckedChange = { sos.updateArmed(it) },
            modifier = Modifier.semantics { contentDescription = "충격 후 위치 자동 기록" })
        Text("충격 후 20초간 취소하지 않으면 휴대폰 위치를 서버에 자동 기록합니다. 보호자 문자는 직접 전송합니다.")
    }
}

@Singleton
class CaneSos @Inject constructor(
    @ApplicationContext private val context: Context,
    private val ble: CaneBleManager,
    private val currentUserId: GetCurrentUserIdUseCase,
    private val guardians: GetGuardiansUseCase,
    @AppClient retrofit: Retrofit,
    @AppClient client: OkHttpClient,
) {
    // Never retry a non-idempotent alarm on a timeout.
    private val api = retrofit.newBuilder().client(client.newBuilder().apply {
        interceptors().removeAll { it is RetryInterceptor }
        retryOnConnectionFailure(false)
        followRedirects(false)
    }.build()).build().create(SosApi::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private var last = ""
    var available by mutableStateOf(false)
        private set

    /** 충격 후 20초 자동 기록 스위치. 사용자가 직접 바꿀 때만 바뀌고, 앱 재시작 · 화면 이탈 · BLE 끊김 후에도 유지된다. */
    var armed by mutableStateOf(prefs.getBoolean(KEY_AUTO_RECORD, false))
        private set
    var seconds by mutableStateOf(0)
        private set
    var alert by mutableStateOf("")
        private set
    var result by mutableStateOf("")
        private set
    var contacts by mutableStateOf(emptyList<Guardian>())
        private set
    var busy by mutableStateOf(false)
        private set
    private var coordinates = ""
    /** 팝업이 뜬 시점의 계정. 그 사이 로그아웃·계정 변경이 있으면 기록·연락처 표시를 하지 않는다. */
    private var alertAccount: String? = null
    private var deadline = 0L

    /** Notify 구독에 성공했는지. false면 Read 폴링 결과로 연결 여부를 판단한다. */
    private var notifying = false
    /** 마지막 Read가 규격 값(IDLE/TEST/FALL)이었는지. */
    private var lastReadValid = false
    /** 팝업을 닫을 때마다 증가. 팝업 표시 중 도착해 보류된 이벤트를 다시 평가하게 한다. */
    private var dismissCount by mutableStateOf(0)

    fun updateArmed(value: Boolean) {
        armed = value
        prefs.edit().putBoolean(KEY_AUTO_RECORD, value).apply()
    }

    fun watch(activity: ComponentActivity) {
        activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                // 연결이 Ready가 될 때마다 Notify를 구독하고, 미지원이면 Read 폴링으로 대체한다.
                launch {
                    ble.state.collectLatest { state ->
                        notifying = false
                        lastReadValid = false
                        refreshAvailable()
                        if (state !is CaneConnectionState.Ready) return@collectLatest
                        notifying = try { ble.enableImpactNotify() } catch (_: SecurityException) { false }
                        Log.i(TAG, if (notifying) "충격 수신: Notify" else "충격 수신: Read 폴링")
                        do {
                            val read = try { ble.readImpact() } catch (_: SecurityException) { null }
                            lastReadValid = read is CaneImpact.Idle || read is CaneImpact.Test || read is CaneImpact.Fall
                            refreshAvailable()
                            if (notifying) break
                            delay(CaneBleSpec.IMPACT_POLL_INTERVAL_MS)
                        } while (isActive)
                    }
                }
                // Notify · Read 결과 모두 ble.impact로 들어온다.
                // available과 묶어, 구독 직후 available이 true가 되기 전에 도착한 이벤트도 놓치지 않는다.
                launch {
                    combine(ble.impact, snapshotFlow { available to dismissCount }) { impact, (ok, _) -> impact to ok }
                        .collect { (impact, ok) -> if (impact != null) handle(impact, ok, activity) }
                }
                // 카운트다운 · 자동 기록
                try {
                    while (isActive) {
                        tick()
                        delay(1000)
                    }
                } finally {
                    available = false
                    seconds = 0
                }
            }
        }
    }

    private fun refreshAvailable() {
        available = ble.isReady && (notifying || lastReadValid)
    }

    private fun handle(impact: CaneImpact, available: Boolean, activity: ComponentActivity) {
        if (impact is CaneImpact.Locked) {
            if (ble.isReady) ble.onAuthExpired()
            return
        }
        val key = impact.eventKey ?: return
        if (!available || key == last || !(alert.isEmpty() || alert.startsWith("TEST:"))) return
        last = key
        result = ""
        contacts = emptyList()
        coordinates = ""
        alertAccount = currentUserId()
        alert = key
        deadline = SystemClock.elapsedRealtime() + AUTO_RECORD_DELAY_MS
        seconds = if (armed || impact is CaneImpact.Test) (AUTO_RECORD_DELAY_MS / 1000).toInt() else 0
        @Suppress("DEPRECATION")
        activity.window.decorView.announceForAccessibility(
            if (impact is CaneImpact.Test) "SOS 테스트입니다. 전송하지 않습니다."
            else "지팡이에 충격이 감지됐습니다. 도움이 필요하신가요?"
        )
    }

    private fun tick() {
        if (seconds > 0 && alert.isNotEmpty() && !busy && result.isEmpty()) {
            seconds = ((deadline - SystemClock.elapsedRealtime() + 999) / 1000).coerceAtLeast(0L).toInt()
            if (seconds == 0 && (armed || alert.startsWith("TEST:"))) confirm(automatic = true)
        }
    }

    fun dismiss() {
        if (busy) return
        seconds = 0
        alert = ""
        contacts = emptyList()
        coordinates = ""
        dismissCount++
    }

    @Suppress("MissingPermission")
    private suspend fun locate(): Location? = withTimeoutOrNull(8000L) {
        suspendCancellableCoroutine<Location?> { c ->
            val token = CancellationTokenSource()
            c.invokeOnCancellation { token.cancel() }
            LocationServices.getFusedLocationProviderClient(context)
                .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, token.token)
                .addOnCompleteListener { task ->
                    if (c.isActive) c.resume(if (task.isSuccessful) task.result else null)
                }
        }
    }?.takeIf { SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos in 0L..30_000_000_000L }

    fun confirm(automatic: Boolean = false) {
        if (busy || result.isNotEmpty() || alert.isEmpty()) return
        seconds = 0
        if (alert.startsWith("TEST:")) {
            result = "테스트 완료. 위치 조회, 서버 전송, 문자 발송 없음."
            return
        }
        if (!alert.startsWith("FALL:")) return
        busy = true
        scope.launch {
            try {
                val requestEvent = alert
                launch {
                    val list = runCatching { withTimeout(9000L) { guardians().getOrThrow() } }.getOrNull()
                    if (alert == requestEvent && sameAccount(alertAccount, currentUserId())) contacts = list.orEmpty().filter { it.phone.isNotBlank() }
                }
                val loc = runCatching { locate() }.getOrNull()
                if (loc != null) coordinates = " 현재 위치 https://maps.google.com/?q=" + loc.latitude + "," + loc.longitude
                val account = alertAccount
                result = when {
                    account == null -> "로그인 상태가 아니어서 기록하지 못했습니다."
                    !sameAccount(account, currentUserId()) -> "계정이 바뀌어 기록하지 않았습니다."
                    loc == null -> "현재 위치를 얻지 못해 기록하지 못했습니다."
                    else -> {
                        val response = withTimeout(12000L) {
                            api.record(SosBody(if (automatic) EVENT_AUTO else EVENT_CONFIRMED, loc.latitude, loc.longitude))
                        }
                        response.body()?.close()
                        response.errorBody()?.close()
                        if (response.code() == 201) "서버에 SOS를 기록했습니다. 이메일이 등록된 보호자에게 알림 메일이 발송됩니다."
                        else "서버 기록 미확인 (HTTP " + response.code() + ")."
                    }
                }
            } catch (_: Exception) {
                result = "서버 기록 여부를 확인할 수 없습니다."
            } finally {
                busy = false
            }
        }
    }

    fun compose(context: Context, phone: String) {
        if (!alert.startsWith("FALL:")) return
        if (phone.isNotEmpty() && !sameAccount(alertAccount, currentUserId())) {
            contacts = emptyList()
            result = "계정이 바뀌었습니다. 번호를 직접 확인하세요."
            return
        }
        val intent = Intent(Intent.ACTION_SENDTO, if (phone.isEmpty()) Uri.parse("smsto:") else Uri.fromParts("smsto", phone, null))
            .putExtra("sms_body", "AI-Cane 사용자입니다. 도움이 필요합니다. 연락해 주세요." + coordinates)
        try { context.startActivity(intent) } catch (_: Exception) {
            result = "문자 앱을 열지 못했습니다. 직접 연락해 주세요."
        }
    }

    private companion object {
        const val TAG = "CaneSos"
        const val PREFS_NAME = "cane_sos"
        const val KEY_AUTO_RECORD = "auto_record"
        const val AUTO_RECORD_DELAY_MS = 20_000L
        /** 충격 후 사용자가 직접 확인한 넘어짐 */
        const val EVENT_CONFIRMED = "fall"
        /** 충격 후 응답이 없어 자동 기록한 넘어짐 */
        const val EVENT_AUTO = "fall_detected"
    }
}

@Composable
fun SosDialog(sos: CaneSos) {
    val event = sos.alert
    if (event.isEmpty()) return
    val test = event.startsWith("TEST:")
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = {},
        title = { Text(if (test) "SOS 수신 테스트" else "지팡이 충격 감지") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).semantics { liveRegion = LiveRegionMode.Assertive }) {
                if (sos.seconds > 0) Text(if (test) "연습 종료까지 ${sos.seconds}초" else "위치 자동 기록까지 ${sos.seconds}초")
                when {
                    sos.busy -> {
                        Text("서버 기록 확인 중입니다. 문자는 별도로 전송하세요.")
                        Button(onClick = { sos.compose(context, "") }) { Text("바로 문자 작성") }
                    }
                    sos.result.isNotEmpty() -> {
                        Text(sos.result)
                        if (!test) {
                            Text("문자는 자동 발송되지 않습니다. 문자 앱에서 수신자와 내용을 확인하고 전송해 주세요.")
                            if (sos.contacts.isEmpty()) Text("보호자 목록을 확인할 수 없으면 번호를 직접 입력하세요.")
                            if (sos.contacts.isEmpty()) Button(onClick = { sos.compose(context, "") }) { Text("문자 작성") }
                            sos.contacts.forEach { person ->
                                Button(onClick = { sos.compose(context, person.phone) }) { Text(person.name + "에게 문자 작성") }
                            }
                        }
                    }
                    test -> Text("연습 신호입니다. 위치 조회나 외부 전송은 없습니다.")
                    else -> Text("도움이 필요하신가요? 확인하면 현재 휴대폰 위치를 서버에 기록하고 보호자 문자 작성을 준비합니다.")
                }
            }
        },
        confirmButton = {
            if (!sos.busy && sos.result.isEmpty()) Button(onClick = { sos.confirm() }) {
                Text(if (test) "테스트 확인" else "SOS 기록 및 문자 준비")
            }
        },
        dismissButton = {
            if (!sos.busy) TextButton(onClick = sos::dismiss) {
                Text(if (sos.result.isEmpty()) "괜찮아요" else "닫기")
            }
        }
    )
}
