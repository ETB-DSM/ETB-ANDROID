package com.aicane.app.ui.screen.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.aicane.app.domain.model.GuardianErrorKind
import com.aicane.app.domain.model.guardianErrorMessage
import com.aicane.app.domain.validation.EmailValidator
import com.aicane.app.domain.validation.isSelfEmail
import com.aicane.app.presentation.guardian.GuardianViewModel
import com.aicane.app.ui.component.AiCaneTextField
import com.aicane.app.ui.component.BackButton
import com.aicane.app.ui.component.FullWidthPillButton
import com.aicane.app.ui.component.PillButtonVariant
import com.aicane.app.ui.component.StepIndicator
import com.aicane.app.ui.theme.*

private const val CODE_LENGTH = 6

@Composable
fun GuardianScreen(
    onSkip: () -> Unit = {},
    standalone: Boolean = false,
    onBack: () -> Unit = {},
    viewModel: GuardianViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()

    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    // 코드를 새 주소로 보내거나 코드 단계가 초기화되면 입력한 코드도 지운다.
    var code by remember(uiState.codeSentTo) { mutableStateOf("") }

    // 입력을 시작한 뒤에만 형식 오류를 보여준다. 버튼은 형식이 맞을 때만 켜진다.
    val emailValid = EmailValidator.isValid(email.trim())
    val emailInvalid = email.isNotBlank() && !emailValid
    val selfEmail = emailValid && isSelfEmail(email, uiState.accountEmail)
    val codeStep = uiState.codeSentTo != null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            Spacer(Modifier.height(24.dp))

            if (standalone) BackButton(onClick = onBack) else StepIndicator(current = 2, total = 2)

            Spacer(Modifier.height(32.dp))

            Text(text = "보호자 등록", style = DisplayMd, color = Ink)

            Spacer(Modifier.height(8.dp))

            Text(
                text = "SOS가 발생하면 보호자에게 위치가 담긴 알림 메일을 보내요.\n보호자 메일로 받은 인증 코드를 입력하면 등록돼요.",
                style = BodyMd,
                color = TextBody,
            )

            Spacer(Modifier.height(32.dp))

            AiCaneTextField(
                value = name,
                onValueChange = { name = it; viewModel.clearError() },
                label = "보호자 이름",
                placeholder = "이름을 입력하세요",
            )

            Spacer(Modifier.height(16.dp))

            AiCaneTextField(
                value = email,
                onValueChange = { email = it; viewModel.onEmailChanged(it) },
                label = "이메일",
                placeholder = "guardian@example.com",
                keyboardType = KeyboardType.Email,
                isError = emailInvalid || selfEmail || (!codeStep && uiState.errorMessage.isNotEmpty()),
                errorMessage = when {
                    emailInvalid -> "이메일 형식이 올바르지 않습니다."
                    selfEmail    -> guardianErrorMessage(GuardianErrorKind.SelfEmail)
                    else         -> uiState.errorMessage
                },
                caption = "SOS가 발생하면 이 주소로 위치가 담긴 알림 메일을 보냅니다.",
            )

            if (codeStep) {
                Spacer(Modifier.height(24.dp))

                Text(
                    text = "${uiState.codeSentTo}로 인증 코드를 보냈어요. 보호자에게 메일함을 확인해 달라고 하세요. (${uiState.codeExpiresMin}분 이내)",
                    style = BodySm,
                    color = TextBody,
                )

                Spacer(Modifier.height(12.dp))

                AiCaneTextField(
                    value = code,
                    onValueChange = { input ->
                        code = input.filter(Char::isDigit).take(CODE_LENGTH)
                        viewModel.clearError()
                    },
                    label = "인증 코드",
                    placeholder = "6자리 숫자",
                    keyboardType = KeyboardType.NumberPassword,
                    isError = uiState.errorMessage.isNotEmpty(),
                    errorMessage = uiState.errorMessage,
                )

                Spacer(Modifier.height(12.dp))

                ResendCodeText(
                    remainingSec = uiState.resendRemainingSec,
                    sending = uiState.isSending,
                    onResend = { viewModel.sendCode(email) },
                )
            }

            Spacer(Modifier.height(24.dp))
        }

        if (codeStep) {
            FullWidthPillButton(
                text = "인증하고 등록",
                onClick = { viewModel.register(name, email, code) },
                isLoading = uiState.isLoading,
                enabled = name.isNotBlank() && code.length == CODE_LENGTH && !uiState.isLoading,
            )
        } else {
            FullWidthPillButton(
                text = "인증 코드 받기",
                onClick = { viewModel.sendCode(email) },
                isLoading = uiState.isSending,
                enabled = name.isNotBlank() && emailValid && !selfEmail && !uiState.isSending,
            )
        }

        if (!standalone) {
            Spacer(Modifier.height(12.dp))
            FullWidthPillButton(
                text = "나중에 등록하기",
                onClick = onSkip,
                variant = PillButtonVariant.Subtle,
            )
        }

        Spacer(Modifier.height(24.dp))
    }
}

/** "다시 받기". 대기 시간 동안은 남은 시간을 보여 주고 누를 수 없다. */
@Composable
internal fun ResendCodeText(remainingSec: Int, sending: Boolean, onResend: () -> Unit) {
    val ready = remainingSec == 0 && !sending
    Text(
        text = when {
            sending -> "보내는 중…"
            remainingSec > 0 -> "다시 받기 (%d:%02d)".format(remainingSec / 60, remainingSec % 60)
            else -> "인증 코드 다시 받기"
        },
        style = BodySmStrong,
        color = if (ready) Ink else TextMute,
        modifier = Modifier.clickable(enabled = ready, onClick = onResend),
    )
}
