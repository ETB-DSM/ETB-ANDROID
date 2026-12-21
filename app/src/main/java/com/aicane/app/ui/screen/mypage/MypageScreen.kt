package com.aicane.app.ui.screen.mypage

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aicane.app.LocalCaneSos
import com.aicane.app.ble.CaneConnectionState
import com.aicane.app.domain.model.Guardian
import com.aicane.app.presentation.mypage.MypageViewModel
import com.aicane.app.ui.component.AiCaneTextField
import com.aicane.app.ui.component.BackButton
import com.aicane.app.ui.component.FullWidthPillButton
import com.aicane.app.ui.component.PillButtonVariant
import com.aicane.app.ui.screen.destination.DeleteConfirmDialog
import com.aicane.app.ui.screen.setup.ResendCodeText
import com.aicane.app.ui.theme.*

@Composable
fun MypageScreen(
    onBack: () -> Unit,
    onNavigateToCaneConnect: () -> Unit,
    onNavigateToAddGuardian: () -> Unit,
    viewModel: MypageViewModel = hiltViewModel(),
) {
    // 보호자 등록·지팡이 연결 화면에서 돌아오거나 앱으로 복귀할 때마다 다시 불러온다.
    // 처음 표시될 때도 ON_RESUME이 오므로 ViewModel init에서는 불러오지 않는다.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.load()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val uiState by viewModel.uiState.collectAsState()
    val caneState by viewModel.caneState.collectAsState()

    uiState.guardianToEditEmail?.let { guardian ->
        GuardianEmailDialog(
            guardian = guardian,
            errorMessage = uiState.emailEditError,
            isSaving = uiState.isSavingEmail,
            codeSentTo = uiState.codeSentTo,
            codeExpiresMin = uiState.codeExpiresMin,
            resendRemainingSec = uiState.resendRemainingSec,
            isSendingCode = uiState.isSendingCode,
            onEmailChange = viewModel::onGuardianEmailChanged,
            onSendCode = viewModel::sendGuardianCode,
            onSave = viewModel::saveGuardianEmail,
            onDismiss = viewModel::cancelEditGuardianEmail,
        )
    }

    uiState.guardianToDelete?.let { guardian ->
        DeleteConfirmDialog(
            title = "\"${guardian.name}\" 보호자를 삭제할까요?",
            message = "삭제한 보호자는 복구할 수 없어요.",
            onConfirm = { viewModel.deleteGuardian() },
            onDismiss = { viewModel.cancelDeleteGuardian() },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Canvas)
            .verticalScroll(rememberScrollState()),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Ink)
                .statusBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 30.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BackButton(onClick = onBack, isDark = true)
                    Spacer(Modifier.width(14.dp))
                    Text(text = "마이페이지", style = BodyMdStrong, color = TextMute)
                }

                val initial = uiState.userName.trim().firstOrNull()?.toString() ?: "?"
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .clip(CircleShape)
                            .background(InkElevated)
                            .border(3.dp, OnInk, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = initial, style = DisplaySm, color = OnInk)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = uiState.userName.ifEmpty { "사용자" },
                            style = DisplayMd,
                            color = OnInk,
                            maxLines = 1,
                        )
                        Text(
                            text = uiState.userEmail,
                            style = BodySm,
                            color = TextMute,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val deviceChip = if (caneState is CaneConnectionState.Ready) "지팡이 연결됨" else "지팡이 미연결"
                    val guardChip  = if (uiState.guardians.isNotEmpty()) "보호자 ${uiState.guardians.size}명 등록됨" else "보호자 미등록"
                    listOf(deviceChip, guardChip).forEach { label ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(InkElevated)
                                .padding(horizontal = 16.dp, vertical = 9.dp),
                        ) {
                            Text(text = label, style = BodySmStrong, color = OnInk)
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            if (uiState.isLoading) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Ink)
                }
            } else {
                MyCaneCard(
                    state = caneState,
                    sosAvailable = LocalCaneSos.current.available,
                    onConnect = onNavigateToCaneConnect,
                    onDisconnect = viewModel::disconnectCane,
                )

                ListSectionCard(
                    title = "보호자",
                    isEmpty = uiState.guardians.isEmpty(),
                    emptyText = "등록된 보호자가 없어요",
                    canAdd = uiState.canAddGuardian,
                    onAdd = onNavigateToAddGuardian,
                ) {
                    uiState.guardians.forEach { guardian ->
                        GuardianRow(
                            guardian = guardian,
                            onEditEmail = { viewModel.startEditGuardianEmail(guardian) },
                            onDelete = { viewModel.confirmDeleteGuardian(guardian) },
                        )
                    }
                }

                if (uiState.errorMessage.isNotEmpty()) {
                    Text(text = uiState.errorMessage, style = BodySm, color = TextBody)
                }
            }

            FullWidthPillButton(
                text = "로그아웃",
                onClick = { viewModel.logout() },
                variant = PillButtonVariant.Danger,
            )
        }

        NavigationBarPadding()
    }
}

@Composable
private fun ListSectionCard(
    title: String,
    isEmpty: Boolean,
    emptyText: String,
    canAdd: Boolean,
    onAdd: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CanvasSoft)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = title, style = BodySmStrong, color = TextBody)
            if (canAdd) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Canvas)
                        .border(1.dp, Ink, RoundedCornerShape(999.dp))
                        .clickable { onAdd() }
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Text(text = "+ 추가", style = BodySmStrong, color = Ink)
                }
            }
        }
        if (isEmpty) {
            Text(text = emptyText, style = BodySm, color = TextMute)
        } else {
            content()
        }
    }
}

/** 내 지팡이(BLE) 카드. 지팡이는 서버에 등록하지 않고 BLE 연결 상태로만 보여준다. */
@Composable
private fun MyCaneCard(
    state: CaneConnectionState,
    sosAvailable: Boolean,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    val (title, detail) = when (state) {
        is CaneConnectionState.Ready ->
            "${state.device.name} …${state.device.shortAddress}" to
                (if (sosAvailable) "연결됨 · SOS 수신 가능" else "연결됨 · SOS 수신 확인 중")
        is CaneConnectionState.Connecting -> "연결 중…" to "${state.device.name} …${state.device.shortAddress}"
        is CaneConnectionState.Reconnecting -> "다시 연결하는 중…" to "${state.device.name} …${state.device.shortAddress}"
        is CaneConnectionState.AwaitingAuth, is CaneConnectionState.Authenticating ->
            "인증이 필요해요" to "지팡이의 8자리 코드를 입력해주세요"
        else -> "연결된 지팡이가 없어요" to "지팡이를 켜고 연결해주세요"
    }
    val ready = state is CaneConnectionState.Ready
    val busy = state is CaneConnectionState.Connecting || state is CaneConnectionState.Reconnecting ||
        state is CaneConnectionState.AwaitingAuth || state is CaneConnectionState.Authenticating
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CanvasSoft)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(text = "내 지팡이", style = BodySmStrong, color = TextBody)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = BodyMdStrong, color = Ink)
                Spacer(Modifier.height(2.dp))
                Text(text = detail, style = Caption, color = TextMute)
            }
            Text(
                text = when {
                    ready -> "연결 해제"
                    busy -> "이어서 하기"
                    else -> "연결하기"
                },
                style = BodySm,
                color = if (ready) Error else Ink,
                modifier = Modifier.clickable { if (ready) onDisconnect() else onConnect() },
            )
        }
    }
}

@Composable
private fun GuardianRow(guardian: Guardian, onEditEmail: () -> Unit, onDelete: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = guardian.name, style = BodyMdStrong, color = Ink)
            Spacer(Modifier.height(2.dp))
            if (guardian.email == null) {
                Text(text = "이메일 미등록 · SOS 알림을 받지 못해요", style = Caption, color = Error)
            } else {
                Text(text = guardian.email, style = Caption, color = TextMute)
                Text(
                    // SOS 메일은 인증된 보호자에게만 간다(서버).
                    text = if (guardian.emailVerified) "인증됨" else "인증 필요 · SOS 알림을 받지 못해요",
                    style = Caption,
                    color = if (guardian.emailVerified) Success else Error,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                // 미인증 보호자는 같은 다이얼로그에서 지금 주소로 코드를 받아 인증한다.
                text = if (guardian.emailVerified) "이메일" else "인증하기",
                style = if (guardian.emailVerified) BodySm else BodySmStrong,
                color = Ink,
                modifier = Modifier.clickable { onEditEmail() },
            )
            Text(
                text = "삭제",
                style = BodySm,
                color = Error,
                modifier = Modifier.clickable { onDelete() },
            )
        }
    }
}

/**
 * 보호자 이메일 수정·인증. 1단계: 이메일 입력 → "인증 코드 받기". 2단계: 코드 입력(+ 다시 받기) → "저장".
 * 코드를 받은 뒤 이메일을 바꾸면 1단계로 돌아간다(ViewModel.onGuardianEmailChanged).
 */
@Composable
private fun GuardianEmailDialog(
    guardian: Guardian,
    errorMessage: String,
    isSaving: Boolean,
    codeSentTo: String?,
    codeExpiresMin: Int,
    resendRemainingSec: Int,
    isSendingCode: Boolean,
    onEmailChange: (String) -> Unit,
    onSendCode: (String) -> Unit,
    onSave: (email: String, code: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var email by remember(guardian.guardianId) { mutableStateOf(guardian.email.orEmpty()) }
    var code by remember(guardian.guardianId, codeSentTo) { mutableStateOf("") }
    val codeStep = codeSentTo != null
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Canvas,
        title = {
            Text(text = "\"${guardian.name}\" 보호자 이메일", style = BodyMdStrong, color = Ink)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "SOS가 발생하면 이 주소로 위치가 담긴 알림 메일을 보냅니다. 이 주소로 받은 인증 코드를 입력해야 저장돼요.",
                    style = BodySm,
                    color = TextBody,
                )
                AiCaneTextField(
                    value = email,
                    onValueChange = { email = it; onEmailChange(it) },
                    label = "",
                    placeholder = "guardian@example.com",
                    keyboardType = KeyboardType.Email,
                    isError = !codeStep && errorMessage.isNotEmpty(),
                    errorMessage = errorMessage,
                    enabled = !isSaving,
                )
                if (codeStep) {
                    Text(
                        text = "${codeSentTo}로 인증 코드를 보냈어요. (${codeExpiresMin}분 이내)",
                        style = Caption,
                        color = TextBody,
                    )
                    AiCaneTextField(
                        value = code,
                        onValueChange = { input -> code = input.filter(Char::isDigit).take(6) },
                        label = "",
                        placeholder = "인증 코드 6자리",
                        keyboardType = KeyboardType.NumberPassword,
                        isError = errorMessage.isNotEmpty(),
                        errorMessage = errorMessage,
                        enabled = !isSaving,
                    )
                    ResendCodeText(
                        remainingSec = resendRemainingSec,
                        sending = isSendingCode,
                        onResend = { onSendCode(email) },
                    )
                }
            }
        },
        confirmButton = {
            if (codeStep) {
                TextButton(onClick = { onSave(email, code) }, enabled = !isSaving && code.length == 6) {
                    Text(text = "저장", style = BodySmStrong, color = Ink)
                }
            } else {
                TextButton(onClick = { onSendCode(email) }, enabled = !isSendingCode) {
                    Text(text = if (isSendingCode) "보내는 중…" else "인증 코드 받기", style = BodySmStrong, color = Ink)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text(text = "취소", style = BodySm, color = TextBody)
            }
        },
    )
}

@Composable
private fun NavigationBarPadding() {
    Spacer(Modifier.navigationBarsPadding())
}
