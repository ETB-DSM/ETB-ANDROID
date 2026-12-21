package com.aicane.app.ui.screen.cane

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aicane.app.ble.AuthReason
import com.aicane.app.ble.BlePermissions
import com.aicane.app.ble.CaneBleSpec
import com.aicane.app.ble.CaneConnectionState
import com.aicane.app.ble.CaneResponse
import com.aicane.app.ble.FailReason
import com.aicane.app.ble.ScannedCane
import com.aicane.app.presentation.cane.CaneConnectViewModel
import com.aicane.app.ui.component.BackButton
import com.aicane.app.ui.component.CodeInput
import com.aicane.app.ui.component.FullWidthPillButton
import com.aicane.app.ui.component.PillButtonVariant
import com.aicane.app.ui.component.StepIndicator
import com.aicane.app.ui.theme.*

/**
 * 온보딩 1단계로 쓸 때 다음 단계로 넘어가는 동작. null이면 일반 모드.
 * 연결 전 화면(LightScaffold)은 "나중에 연결", 연결 완료 화면(ReadyContent)은 "다음"으로 이 동작을 호출한다.
 */
private val LocalOnboardingNext = compositionLocalOf<(() -> Unit)?> { null }

/**
 * 지팡이 BLE 연결 화면.
 * [onboardingNext]가 있으면 온보딩 1/2단계로 동작한다(뒤로 가기 대신 단계 표시, 하단에 건너뛰기·다음 버튼).
 */
@Composable
fun CaneConnectScreen(
    onBack: () -> Unit,
    onboardingNext: (() -> Unit)? = null,
    viewModel: CaneConnectViewModel = hiltViewModel(),
) {
    CompositionLocalProvider(LocalOnboardingNext provides onboardingNext) {
        CaneConnectContent(onBack = onBack, viewModel = viewModel)
    }
}

@Composable
private fun CaneConnectContent(
    onBack: () -> Unit,
    viewModel: CaneConnectViewModel,
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    // 시스템 권한 창을 다시 띄울 수 있는지. 거부 결과를 받은 시점에 rationale로 판단해 상태로 보관한다.
    // (rationale 값은 Compose가 관찰할 수 없으므로 composition 중에 계산하지 않는다.)
    var canAskAgain by rememberSaveable { mutableStateOf(true) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.any { !it }) {
            val activity = context as? Activity
            canAskAgain = activity != null &&
                BlePermissions.required().any { ActivityCompat.shouldShowRequestPermissionRationale(activity, it) }
        }
        viewModel.refreshPrerequisites()
    }
    val enableBluetoothLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { viewModel.refreshPrerequisites() }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshPrerequisites()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        if (uiState.bleSupported && !BlePermissions.hasAll(context)) {
            permissionLauncher.launch(BlePermissions.required())
        }
    }

    // "다시 묻지 않음" 상태면 시스템 창이 뜨지 않으므로 앱 설정으로 보낸다.
    val requestPermission = {
        if (canAskAgain) {
            permissionLauncher.launch(BlePermissions.required())
        } else {
            // "다시 묻지 않음" 상태 → 앱 설정으로 이동
            context.openAppSettings()
        }
    }

    val connection = uiState.connection
    when {
        !uiState.bleSupported -> PrerequisiteContent(
            onBack = onBack,
            title = "지팡이 연결을 지원하지 않는 기기예요",
            body = "이 휴대폰은 블루투스 저전력(BLE)을 지원하지 않아요. 지팡이 진동 없이 화면 안내로 길안내를 받을 수 있어요.",
            buttonText = "돌아가기",
            onClick = onBack,
        )
        !uiState.hasPermission -> PrerequisiteContent(
            onBack = onBack,
            title = "블루투스 권한이 필요해요",
            body = if (canAskAgain) {
                "지팡이를 찾고 연결하려면 근처 기기 권한을 허용해주세요."
            } else {
                "설정 > 권한에서 근처 기기 권한을 허용해주세요."
            },
            buttonText = if (canAskAgain) "권한 허용" else "설정 열기",
            onClick = requestPermission,
        )
        !uiState.bluetoothEnabled -> PrerequisiteContent(
            onBack = onBack,
            title = "블루투스가 꺼져 있어요",
            body = "지팡이와 연결하려면 블루투스를 켜주세요.",
            buttonText = "블루투스 켜기",
            onClick = { enableBluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) },
        )
        !uiState.locationServiceOn -> PrerequisiteContent(
            onBack = onBack,
            title = "위치 서비스를 켜주세요",
            body = "이 기기에서는 위치 서비스가 켜져 있어야 지팡이를 찾을 수 있어요.",
            buttonText = "위치 설정 열기",
            onClick = { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) },
        )
        connection is CaneConnectionState.Connecting -> ProgressContent(
            onBack = onBack,
            title = "연결 중…",
            body = "${connection.device.name} …${connection.device.shortAddress}",
            secondaryText = "취소",
            onSecondary = viewModel::disconnect,
        )
        connection is CaneConnectionState.Reconnecting -> ProgressContent(
            onBack = onBack,
            title = "다시 연결하는 중…",
            body = "연결이 끊겨 다시 시도하고 있어요 (${connection.attempt}/${CaneBleSpec.RECONNECT_BACKOFF_MS.size})",
            secondaryText = "연결 해제",
            onSecondary = viewModel::disconnect,
        )
        connection is CaneConnectionState.AwaitingAuth || connection is CaneConnectionState.Authenticating -> AuthContent(
            onBack = onBack,
            code = uiState.code,
            reason = (connection as? CaneConnectionState.AwaitingAuth)?.reason,
            authError = uiState.authError,
            isSubmitting = uiState.isSubmitting || connection is CaneConnectionState.Authenticating,
            onCodeChange = viewModel::onCodeChange,
            onSubmit = viewModel::submitCode,
            onDisconnect = viewModel::disconnect,
        )
        connection is CaneConnectionState.Ready -> ReadyContent(
            onBack = onBack,
            device = connection.device,
            lastResponse = uiState.lastResponse,
            onDisconnect = viewModel::disconnect,
        )
        connection is CaneConnectionState.Failed -> FailedContent(
            onBack = onBack,
            reason = connection.reason,
            canRetry = connection.device != null && connection.reason != FailReason.SERVICE_NOT_FOUND,
            onRetry = viewModel::retry,
            onScan = viewModel::startScan,
        )
        else -> ScanContent(
            onBack = onBack,
            isScanning = connection is CaneConnectionState.Scanning,
            devices = uiState.devices,
            onSelect = viewModel::connect,
            onRescan = viewModel::startScan,
        )
    }
}

// ---------------------------------------------------------------------------
// 공통 레이아웃
// ---------------------------------------------------------------------------

@Composable
private fun LightScaffold(
    onBack: () -> Unit,
    bottom: @Composable ColumnScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 24.dp),
    ) {
        val onboardingNext = LocalOnboardingNext.current
        Spacer(Modifier.height(24.dp))
        if (onboardingNext != null) StepIndicator(current = 1, total = 2) else BackButton(onClick = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            content = content,
        )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            bottom()
            if (onboardingNext != null) {
                FullWidthPillButton(text = "나중에 연결", onClick = onboardingNext, variant = PillButtonVariant.Subtle)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun PrerequisiteContent(
    onBack: () -> Unit,
    title: String,
    body: String,
    buttonText: String,
    onClick: () -> Unit,
) {
    LightScaffold(
        onBack = onBack,
        bottom = { FullWidthPillButton(text = buttonText, onClick = onClick) },
    ) {
        Spacer(Modifier.height(28.dp))
        Text(text = title, style = DisplayMd, color = Ink)
        Spacer(Modifier.height(10.dp))
        Text(text = body, style = BodyMd, color = TextBody)
    }
}

@Composable
private fun ProgressContent(
    onBack: () -> Unit,
    title: String,
    body: String,
    secondaryText: String? = null,
    onSecondary: () -> Unit = {},
) {
    LightScaffold(
        onBack = onBack,
        bottom = {
            if (secondaryText != null) {
                FullWidthPillButton(text = secondaryText, onClick = onSecondary, variant = PillButtonVariant.Secondary)
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 120.dp)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator(color = Ink, trackColor = CanvasSoft, strokeWidth = 4.dp, modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(28.dp))
            Text(text = title, style = DisplayMd, color = Ink, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(text = body, style = BodyMd, color = TextBody, textAlign = TextAlign.Center)
        }
    }
}

// ---------------------------------------------------------------------------
// 기기 검색
// ---------------------------------------------------------------------------

@Composable
private fun ScanContent(
    onBack: () -> Unit,
    isScanning: Boolean,
    devices: List<ScannedCane>,
    onSelect: (ScannedCane) -> Unit,
    onRescan: () -> Unit,
) {
    LightScaffold(
        onBack = onBack,
        bottom = {
            FullWidthPillButton(
                text = if (isScanning) "찾는 중…" else "다시 찾기",
                onClick = onRescan,
                variant = PillButtonVariant.Secondary,
                enabled = !isScanning,
            )
        },
    ) {
        Spacer(Modifier.height(28.dp))
        Text(text = "지팡이 연결", style = DisplayMd, color = Ink)
        Spacer(Modifier.height(10.dp))
        Text(text = "지팡이 전원을 켜고 휴대폰 가까이에 두세요.", style = BodyMd, color = TextBody)
        Spacer(Modifier.height(28.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(CanvasSoft)
                .padding(20.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "주변 지팡이", style = BodySmStrong, color = TextBody)
                if (isScanning) BlinkingLabel("찾는 중")
            }
            Spacer(Modifier.height(6.dp))
            if (devices.isEmpty()) {
                Text(
                    text = if (isScanning) "주변 지팡이를 찾고 있어요" else "찾은 지팡이가 없어요",
                    style = BodySm,
                    color = TextMute,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                devices.forEachIndexed { index, device ->
                    if (index > 0) HorizontalDivider(color = SurfacePressed, thickness = 1.dp)
                    DeviceRow(device = device, onClick = { onSelect(device) })
                }
            }
        }
    }
}

@Composable
private fun DeviceRow(device: ScannedCane, onClick: () -> Unit) {
    val level = signalLevel(device.rssi)
    val distance = when (level) {
        3    -> "가까움"
        2    -> "보통"
        else -> "멀리 있음"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "${device.name}, 주소 끝 ${device.shortAddress}, $distance. 눌러서 연결"
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Ink),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "AI", style = BodySmStrong, color = OnInk)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(text = device.name, style = BodyMdStrong, color = Ink)
            Spacer(Modifier.height(2.dp))
            Text(text = "…${device.shortAddress} · $distance", style = Caption, color = TextMute)
        }
        SignalBars(level)
    }
}

@Composable
private fun SignalBars(level: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
        listOf(6.dp, 11.dp, 16.dp).forEachIndexed { index, height ->
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(height)
                    .clip(RoundedCornerShape(1.dp))
                    .background(if (index < level) Ink else SurfacePressed),
            )
        }
    }
}

private fun signalLevel(rssi: Int): Int = when {
    rssi >= -60 -> 3
    rssi >= -75 -> 2
    else        -> 1
}

// ---------------------------------------------------------------------------
// 인증번호 입력
// ---------------------------------------------------------------------------

@Composable
private fun AuthContent(
    onBack: () -> Unit,
    code: String,
    reason: AuthReason?,
    authError: String,
    isSubmitting: Boolean,
    onCodeChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onDisconnect: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    // 진입 시, 그리고 인증 요청이 끝나 입력이 다시 활성화될 때(번호 틀림 등) 키패드를 다시 띄운다.
    LaunchedEffect(isSubmitting) {
        if (!isSubmitting) runCatching { focusRequester.requestFocus() }
    }

    val (message, isError) = when {
        authError.isNotEmpty()          -> authError to true
        reason == AuthReason.WRONG_CODE -> "인증번호가 맞지 않아요. 다시 확인해주세요." to true
        reason == AuthReason.EXPIRED    -> "인증이 만료됐어요. 지팡이에 새로 표시된 번호를 입력해주세요." to true
        reason == AuthReason.RECONNECTED -> "다시 연결됐어요. 지팡이에 새로 표시된 번호를 입력해주세요." to false
        else                            -> "" to false
    }

    LightScaffold(
        onBack = onBack,
        bottom = {
            FullWidthPillButton(
                text = "인증하기",
                onClick = onSubmit,
                enabled = CaneBleSpec.isValidAuthCode(code),
                isLoading = isSubmitting,
            )
            FullWidthPillButton(text = "연결 해제", onClick = onDisconnect, variant = PillButtonVariant.Secondary)
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 눈물방울 아이콘
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .rotate(-45f)
                    .border(
                        width = 5.dp,
                        color = Ink,
                        shape = RoundedCornerShape(topStart = 999.dp, topEnd = 999.dp, bottomEnd = 999.dp, bottomStart = 2.dp),
                    ),
            )
            Spacer(Modifier.height(28.dp))
            Text(text = "인증번호 입력", style = DisplayMd, color = Ink, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Text(
                text = "지팡이에 표시된 ${CaneBleSpec.AUTH_CODE_LENGTH}자리 숫자를 입력해주세요.",
                style = BodyMd,
                color = TextBody,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(28.dp))
        CodeInput(
            value = code,
            onValueChange = onCodeChange,
            length = CaneBleSpec.AUTH_CODE_LENGTH,
            enabled = !isSubmitting,
            isError = isError && code.isEmpty(),
            focusRequester = focusRequester,
            onDone = onSubmit,
        )
        if (message.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = message,
                style = Caption,
                color = if (isError) Error else TextBody,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 연결 완료
// ---------------------------------------------------------------------------

@Composable
private fun ReadyContent(
    onBack: () -> Unit,
    device: ScannedCane,
    lastResponse: CaneResponse?,
    onDisconnect: () -> Unit,
) {
    val onboardingNext = LocalOnboardingNext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Canvas)
            .verticalScroll(rememberScrollState()),
    ) {
        // 마이페이지 헤더와 같은 검은 밴드
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Ink)
                .statusBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // 온보딩에서는 뒤로 갈 화면이 없으므로 뒤로 가기 대신 아래 "다음" 버튼으로 진행한다.
            if (onboardingNext == null) BackButton(onClick = onBack, isDark = true)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            ) {
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(CircleShape)
                        .background(InkElevated)
                        .border(3.dp, OnInk, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "✓", style = DisplaySm, color = OnInk)
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(text = "연결 완료", style = DisplayMd, color = OnInk)
                    Text(text = "이제 지팡이로 길안내를 받아요", style = BodySm, color = TextMute)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DarkChip("인증 완료")
                DarkChip("신호 ${listOf("약함", "보통", "강함")[signalLevel(device.rssi) - 1]}")
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(CanvasSoft)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(text = "연결된 지팡이", style = BodySmStrong, color = TextBody)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(text = device.name, style = BodyMdStrong, color = Ink)
                        Spacer(Modifier.height(2.dp))
                        Text(text = "…${device.shortAddress}", style = Caption, color = TextMute)
                    }
                    if (lastResponse != null) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Canvas)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(Modifier.size(6.dp).clip(CircleShape).background(Ink))
                            Text(text = lastResponse.wireLabel(), style = BodySmStrong, color = Ink)
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            if (onboardingNext != null) {
                FullWidthPillButton(text = "다음", onClick = onboardingNext)
            } else {
                FullWidthPillButton(text = "돌아가기", onClick = onBack)
            }
            com.aicane.app.SosOptions()
            FullWidthPillButton(text = "연결 해제", onClick = onDisconnect, variant = PillButtonVariant.Danger)
        }
        Spacer(Modifier.navigationBarsPadding())
    }
}

@Composable
private fun DarkChip(label: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(InkElevated)
            .padding(horizontal = 16.dp, vertical = 9.dp),
    ) {
        Text(text = label, style = BodySmStrong, color = OnInk)
    }
}

private fun CaneResponse.wireLabel(): String = when (this) {
    CaneResponse.Locked     -> "LOCKED"
    CaneResponse.Ready      -> "READY"
    CaneResponse.Sent       -> "SENT"
    CaneResponse.Play       -> "PLAY"
    CaneResponse.Blocked    -> "BLOCKED"
    CaneResponse.Busy       -> "BUSY"
    CaneResponse.NoMotor    -> "NO MOTOR"
    CaneResponse.Stopped    -> "STOPPED"
    is CaneResponse.Unknown -> raw.ifEmpty { "?" }
}

// ---------------------------------------------------------------------------
// 실패
// ---------------------------------------------------------------------------

@Composable
private fun FailedContent(
    onBack: () -> Unit,
    reason: FailReason,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onScan: () -> Unit,
) {
    val (title, body) = when (reason) {
        FailReason.SERVICE_NOT_FOUND -> "AI-Cane 지팡이가 아니에요" to "선택한 기기에서 지팡이 서비스를 찾지 못했어요. 다른 기기를 선택해주세요."
        FailReason.CONNECT_FAILED    -> "연결하지 못했어요" to "지팡이 전원과 거리를 확인한 뒤 다시 시도해주세요."
        FailReason.RECONNECT_GAVE_UP -> "지팡이 연결이 끊겼어요" to "여러 번 다시 연결했지만 실패했어요. 지팡이 전원을 확인해주세요."
    }
    LightScaffold(
        onBack = onBack,
        bottom = {
            if (canRetry) FullWidthPillButton(text = "다시 연결", onClick = onRetry)
            FullWidthPillButton(
                text = "다른 지팡이 찾기",
                onClick = onScan,
                variant = if (canRetry) PillButtonVariant.Secondary else PillButtonVariant.Primary,
            )
        },
    ) {
        Spacer(Modifier.height(28.dp))
        Text(
            text = title,
            style = DisplayMd,
            color = Ink,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
        )
        Spacer(Modifier.height(10.dp))
        Text(text = body, style = BodyMd, color = TextBody)
    }
}

// ---------------------------------------------------------------------------

@Composable
private fun BlinkingLabel(text: String) {
    val alpha by rememberInfiniteTransition(label = "scanBlink").animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(550, easing = EaseInOut), RepeatMode.Reverse),
        label = "scanBlinkA",
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(Ink.copy(alpha = alpha)))
        Text(text = text, style = Caption, color = TextMute)
    }
}

private fun Context.openAppSettings() {
    startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
    )
}
