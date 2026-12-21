package com.aicane.app.ui.screen.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.aicane.app.domain.validation.EmailValidator
import com.aicane.app.presentation.guardian.GuardianViewModel
import com.aicane.app.ui.component.AiCaneTextField
import com.aicane.app.ui.component.BackButton
import com.aicane.app.ui.component.FullWidthPillButton
import com.aicane.app.ui.component.PillButtonVariant
import com.aicane.app.ui.component.StepIndicator
import com.aicane.app.ui.theme.*

@Composable
fun GuardianScreen(
    onSkip: () -> Unit = {},
    standalone: Boolean = false,
    onBack: () -> Unit = {},
    viewModel: GuardianViewModel = hiltViewModel(),
) {
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    // 입력을 시작한 뒤에만 형식 오류를 보여준다. 등록 버튼은 형식이 맞을 때만 켜진다.
    val emailValid = EmailValidator.isValid(email.trim())
    val emailInvalid = email.isNotBlank() && !emailValid

    val uiState by viewModel.uiState.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
    ) {
        Spacer(Modifier.height(24.dp))

        if (standalone) BackButton(onClick = onBack) else StepIndicator(current = 2, total = 2)

        Spacer(Modifier.height(32.dp))

        Text(text = "보호자 등록", style = DisplayMd, color = Ink)

        Spacer(Modifier.height(8.dp))

        Text(
            text = "SOS가 발생하면 보호자에게 위치가 담긴 알림 메일을 보내요.\n나중에 마이페이지에서 변경할 수 있습니다.",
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
            onValueChange = { email = it; viewModel.clearError() },
            label = "이메일",
            placeholder = "guardian@example.com",
            keyboardType = KeyboardType.Email,
            isError = emailInvalid || uiState.errorMessage.isNotEmpty(),
            errorMessage = when {
                emailInvalid -> "이메일 형식이 올바르지 않습니다."
                else -> uiState.errorMessage
            },
            caption = "SOS가 발생하면 이 주소로 위치가 담긴 알림 메일을 보냅니다.",
        )

        Spacer(Modifier.weight(1f))

        FullWidthPillButton(
            text = "보호자 등록",
            onClick = { viewModel.register(name, email) },
            isLoading = uiState.isLoading,
            enabled = name.isNotBlank() && emailValid && !uiState.isLoading,
        )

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
