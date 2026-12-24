package com.aicane.app.ui.screen.destination

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.aicane.app.ocr.SignText
import com.aicane.app.presentation.destination.DestinationRegViewModel
import com.aicane.app.ui.component.AiCaneTextField
import com.aicane.app.ui.component.BackButton
import com.aicane.app.ui.component.FullWidthPillButton
import com.aicane.app.ui.theme.*

@Composable
fun DestinationRegScreen(
    onBack: () -> Unit,
    prefilledName: String = "",
    prefilledAddress: String = "",
    prefilledLat: Double = 0.0,
    prefilledLng: Double = 0.0,
    viewModel: DestinationRegViewModel = hiltViewModel(),
) {
    var name by remember { mutableStateOf(prefilledName) }
    var targetText by remember { mutableStateOf("") }
    var radius by remember { mutableStateOf(30) }

    val uiState by viewModel.uiState.collectAsState()

    val coordinateText = if (prefilledLat != 0.0 && prefilledLng != 0.0) {
        "%.6f, %.6f".format(prefilledLat, prefilledLng)
    } else {
        "좌표 정보 없음"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            Spacer(Modifier.height(16.dp))

            // 헤더
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                BackButton(onClick = onBack)
                Text(text = "목적지 확인", style = DisplaySm, color = Ink)
            }

            Spacer(Modifier.height(20.dp))

            // 검정 장소 카드
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Ink)
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = prefilledName.ifEmpty { "장소명" },
                    style = DisplaySm,
                    color = OnInk,
                )
                Text(
                    text = prefilledAddress.ifEmpty { "주소 정보 없음" },
                    style = BodySm,
                    color = TextMute,
                )
                Row(
                    modifier = Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(InkElevated)
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    ) {
                        Text(text = coordinateText, style = Caption, color = OnInk)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(OnInk)
                            .height(36.dp)
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "변경",
                            style = BodySmStrong,
                            color = Ink,
                            modifier = Modifier.clickable { onBack() },
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            AiCaneTextField(
                value = name,
                onValueChange = { name = it; viewModel.clearError() },
                label = "저장할 이름",
                placeholder = "예: 집, 회사, 병원",
                isError = uiState.errorMessage.isNotEmpty(),
                errorMessage = uiState.errorMessage,
            )

            Spacer(Modifier.height(16.dp))

            AiCaneTextField(
                value = targetText,
                onValueChange = { targetText = it },
                label = "인식할 텍스트",
                placeholder = "예: 강남역 2번 출구",
                caption = if (targetText.isNotBlank() && !SignText.isUsable(targetText)) {
                    "한글 · 영문 · 숫자 두 글자 미만이면 간판 확인 없이 길안내만 제공해요."
                } else {
                    "목적지 근처에서 지팡이가 간판에서 찾을 글자입니다."
                },
            )

            Spacer(Modifier.height(16.dp))

            Text(text = "도착 인식 반경", style = BodySm, color = TextBody)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(10, 30, 50).forEach { option ->
                    val selected = option == radius
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) Ink else CanvasSoft)
                            .clickable { radius = option },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "${option}m",
                            style = BodyMdStrong,
                            color = if (selected) OnInk else Ink,
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(text = "이 거리 이내 진입 시 도착으로 간주합니다.", style = Caption, color = TextMute)

            Spacer(Modifier.height(32.dp))
        }

        FullWidthPillButton(
            text = "저장",
            onClick = {
                viewModel.save(
                    name = name,
                    targetText = targetText,
                    latitude = prefilledLat,
                    longitude = prefilledLng,
                    radius = radius.toDouble(),
                )
            },
            isLoading = uiState.isLoading,
            enabled = name.isNotBlank()
                && prefilledAddress.isNotBlank()
                && targetText.isNotBlank()
                && !uiState.isLoading,
        )

        Spacer(Modifier.height(24.dp))
    }
}
