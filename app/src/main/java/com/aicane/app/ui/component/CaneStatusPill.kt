package com.aicane.app.ui.component

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.aicane.app.ble.CaneConnectionState
import com.aicane.app.ui.theme.*

/**
 * 홈 화면의 지팡이 연결 상태 pill. 탭하면 연결 화면으로 이동한다.
 * - 연결됨: 검은 pill + 흰 점
 * - 진행 중 / 인증 필요: 회색 pill + 깜빡이는 점
 * - 미연결: 회색 pill + 회색 점
 */
@Composable
fun CaneStatusPill(
    state: CaneConnectionState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isReady = state is CaneConnectionState.Ready
    val isPending = state is CaneConnectionState.Connecting ||
        state is CaneConnectionState.AwaitingAuth ||
        state is CaneConnectionState.Authenticating ||
        state is CaneConnectionState.Reconnecting
    val label = when (state) {
        is CaneConnectionState.Ready          -> "${state.device.name} 연결됨"
        is CaneConnectionState.Connecting     -> "연결 중…"
        is CaneConnectionState.AwaitingAuth   -> "인증번호 입력 필요"
        is CaneConnectionState.Authenticating -> "인증 중…"
        is CaneConnectionState.Reconnecting   -> "재연결 중…"
        else                                  -> "지팡이 연결하기"
    }
    val showChevron = !isReady && state !is CaneConnectionState.Connecting &&
        state !is CaneConnectionState.Authenticating && state !is CaneConnectionState.Reconnecting

    val blinkAlpha by rememberInfiniteTransition(label = "caneBlink").animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(550, easing = EaseInOut), RepeatMode.Reverse),
        label = "caneBlinkA",
    )
    val dotColor = when {
        isReady   -> OnInk
        isPending -> Ink.copy(alpha = blinkAlpha)
        else      -> TextMute
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (isReady) Ink else CanvasSoft)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(text = label, style = BodySmStrong, color = if (isReady) OnInk else Ink)
        if (showChevron) Text(text = "›", style = BodySmStrong, color = TextBody)
    }
}
