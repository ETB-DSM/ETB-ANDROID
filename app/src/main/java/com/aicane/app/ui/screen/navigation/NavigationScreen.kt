package com.aicane.app.ui.screen.navigation

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.aicane.app.ble.CaneConnectionState
import com.aicane.app.ble.CaneResponse
import com.aicane.app.ble.CommandResult
import com.aicane.app.ble.WriteResult
import com.aicane.app.domain.model.NavigationAction
import com.aicane.app.domain.model.TurnType
import com.aicane.app.presentation.navigation.NavigationViewModel
import com.aicane.app.ui.component.FullWidthPillButton
import com.aicane.app.ui.component.PillButtonVariant
import com.aicane.app.ui.theme.*

private val ErrorRed = Color(0xFFE53935)

@Composable
fun NavigationScreen(
    sessionId: String,
    destLat: Double,
    destLng: Double,
    destRadius: Double,
    destName: String = "목적지",
    onNavigateToCaneConnect: () -> Unit = {},
    viewModel: NavigationViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) viewModel.startNavigation(sessionId, destLat, destLng, destRadius)
    }

    LaunchedEffect(Unit) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
            == PackageManager.PERMISSION_GRANTED
        ) {
            viewModel.startNavigation(sessionId, destLat, destLng, destRadius)
        } else {
            permissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    val instruction = uiState.instruction
    val action = instruction?.action ?: NavigationAction.STRAIGHT
    val actionLabel = action.toLabel()
    // 목적지까지 남은 거리 (하단 카드)
    val destDistance = instruction?.distanceMeters?.let { "${it.toInt()}m" } ?: ""
    // 큰 숫자: 다음 회전까지 거리를 우선 표시, 없으면 목적지 거리
    val bigDistance = instruction?.distanceToNextTurn?.let { "${it.toInt()}m" } ?: destDistance
    // 다음 회전 방향 힌트 (예정된 회전이 있을 때만)
    val turnHint = instruction?.nextTurnType?.toHint()
    val background: Color = if (action == NavigationAction.REROUTE) InkElevated else Ink

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(background),
    ) {
        if (uiState.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = OnInk)
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp)
                        .statusBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(text = actionLabel, style = DisplayXL, color = OnInk)
                    Spacer(Modifier.height(8.dp))
                    if (bigDistance.isNotEmpty()) {
                        Text(
                            text = bigDistance,
                            style = BodyLg,
                            color = OnInk.copy(alpha = 0.6f),
                        )
                    }
                    if (turnHint != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = turnHint,
                            style = BodyLg,
                            color = OnInk,
                        )
                    }
                    if (bigDistance.isNotEmpty() || turnHint != null) {
                        Spacer(Modifier.height(16.dp))
                    }
                    val pulseAlpha by rememberInfiniteTransition(label = "pulse").animateFloat(
                        initialValue = 0.25f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(
                            tween(550, easing = EaseInOut),
                            RepeatMode.Reverse,
                        ),
                        label = "pulseA",
                    )
                    val caneReady = uiState.caneState is CaneConnectionState.Ready
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(InkElevated)
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (caneReady) OnInk.copy(alpha = pulseAlpha) else TextMute),
                        )
                        Text(
                            text = if (caneReady) "지팡이로 안내 중" else "지팡이 미연결",
                            style = Caption,
                            color = if (caneReady) OnInk else TextMute,
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                        .background(Canvas)
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 24.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(text = "목적지: $destName", style = BodyMdStrong, color = Ink)
                            if (destDistance.isNotEmpty()) {
                                Spacer(Modifier.height(2.dp))
                                Text(text = "목적지까지 $destDistance 남음", style = BodySm, color = TextBody)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(CanvasSoft)
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                        ) {
                            Text(text = actionLabel, style = BodySmStrong, color = Ink)
                        }
                    }

                    val deviceStatus = uiState.deviceStatus
                    if (deviceStatus != null) {
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(CanvasSoft)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(text = "${deviceStatus.battery}%", style = BodySmStrong, color = Ink)
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (deviceStatus.connected) Ink else TextMute),
                            )
                            Text(
                                text = if (deviceStatus.connected) "연결됨" else "연결 끊김",
                                style = BodySm,
                                color = TextBody,
                            )
                        }
                    }

                    val caneResult = uiState.caneResult
                    if (caneResult != null) {
                        Spacer(Modifier.height(16.dp))
                        Text(text = "지팡이 응답", style = Caption, color = TextMute)
                        Spacer(Modifier.height(8.dp))
                        CaneResultRow(caneResult)
                    }

                    if (uiState.caneState !is CaneConnectionState.Ready) {
                        Spacer(Modifier.height(12.dp))
                        CaneBanner(state = uiState.caneState, onClick = onNavigateToCaneConnect)
                    }

                    if (turnHint != null && instruction?.distanceToNextTurn != null) {
                        Spacer(Modifier.height(20.dp))
                        Text(text = "다음 안내", style = Caption, color = TextMute)
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(CanvasSoft)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(text = turnHint, style = BodyMdStrong, color = Ink)
                            Text(
                                text = "약 ${instruction.distanceToNextTurn.toInt()}m",
                                style = BodySm,
                                color = TextBody,
                            )
                        }
                    }

                    if (uiState.errorMessage.isNotEmpty()) {
                        Spacer(Modifier.height(16.dp))
                        Text(text = uiState.errorMessage, style = BodySm, color = ErrorRed)
                    }

                    Spacer(Modifier.weight(1f))

                    FullWidthPillButton(
                        text = "안내 종료",
                        onClick = { viewModel.cancelNavigation(sessionId) },
                        variant = PillButtonVariant.Danger,
                    )
                }
            }
        }
    }
}

private fun NavigationAction.toLabel(): String = when (this) {
    NavigationAction.STRAIGHT      -> "직진"
    NavigationAction.PREPARE_LEFT  -> "좌회전 준비"
    NavigationAction.LEFT          -> "좌회전"
    NavigationAction.PREPARE_RIGHT -> "우회전 준비"
    NavigationAction.RIGHT         -> "우회전"
    NavigationAction.ARRIVED       -> "도착"
    NavigationAction.REROUTE       -> "경로 재탐색"
}

private fun TurnType.toHint(): String? = when (this) {
    TurnType.LEFT     -> "좌회전 예정"
    TurnType.RIGHT    -> "우회전 예정"
    TurnType.STRAIGHT -> null
}

/** 마지막 명령 결과. BLE 쓰기 실패와 지팡이 처리 결과(Read)를 구분해 보여준다. */
@Composable
private fun CaneResultRow(result: CommandResult) {
    val label = when {
        result.write is WriteResult.Failure -> "전송 실패"
        else -> when (val response = result.response) {
            null                    -> "응답 확인 실패"
            CaneResponse.Play       -> "진동 전달됨"
            CaneResponse.Sent       -> "명령 처리 중"
            CaneResponse.Blocked    -> "장애물로 방향 안내 보류"
            CaneResponse.Busy       -> "다른 진동 실행 중"
            CaneResponse.NoMotor    -> "진동모터 오류"
            CaneResponse.Stopped    -> "방향 안내 중지됨"
            CaneResponse.Ready      -> "명령 대기 중"
            CaneResponse.Locked     -> "인증 만료"
            is CaneResponse.Unknown -> "알 수 없는 응답 (${response.raw})"
        }
    }
    // 정상 전달은 회색 카드, 안내가 막힌 경우는 테두리 카드로 구분한다.
    val normal = result.write is WriteResult.Success &&
        (result.response == CaneResponse.Play || result.response == CaneResponse.Sent || result.response == CaneResponse.Stopped)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (normal) CanvasSoft else Canvas)
            .then(if (normal) Modifier else Modifier.border(1.dp, SurfacePressed, RoundedCornerShape(12.dp)))
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = BodyMdStrong, color = Ink, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text(text = result.command.wire, style = BodySm, color = TextBody)
    }
}

/** 지팡이가 인증 완료 상태가 아닐 때 하단 카드에 띄우는 배너. 탭하면 연결 화면으로 이동. */
@Composable
private fun CaneBanner(state: CaneConnectionState, onClick: () -> Unit) {
    val (message, action) = when (state) {
        is CaneConnectionState.Reconnecting   -> "지팡이 재연결 중… (${state.attempt}회)" to "보기 ›"
        is CaneConnectionState.AwaitingAuth   -> "지팡이 인증번호를 다시 입력해주세요" to "입력 ›"
        is CaneConnectionState.Authenticating -> "지팡이 인증 중…" to ""
        is CaneConnectionState.Connecting     -> "지팡이 연결 중…" to ""
        is CaneConnectionState.Failed         -> "지팡이 연결이 끊겼어요" to "다시 연결 ›"
        else                                  -> "지팡이가 연결되지 않았어요" to "연결 ›"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Ink)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = message, style = BodySm, color = OnInk, modifier = Modifier.weight(1f))
        if (action.isNotEmpty()) Text(text = action, style = BodySmStrong, color = OnInk)
    }
}
