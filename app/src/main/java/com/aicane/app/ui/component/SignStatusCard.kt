package com.aicane.app.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.aicane.app.ocr.SignState
import com.aicane.app.ui.theme.*

/** 간판 확인 상태와 '다시 확인' 버튼. */
@Composable
fun SignStatusCard(state: SignState, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val message = when (state) {
        SignState.Unavailable -> "간판 문구가 없어 길안내만 진행합니다."
        SignState.Unsupported -> "이 지팡이는 간판 확인을 지원하지 않습니다."
        SignState.Waiting     -> "목적지 30m 이내에서 간판을 확인합니다."
        SignState.Scanning    -> "간판을 확인하는 중입니다."
        SignState.Matched     -> "목적지 간판과 같은 글자를 찾았습니다. 입구를 확인하세요."
        SignState.NotFound    -> "간판을 확인하지 못했습니다. 다시 시도할 수 있습니다."
        SignState.Interrupted -> "간판 확인이 중단됐습니다."
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CanvasSoft)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(
            text = message,
            style = BodySm,
            color = Ink,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (state == SignState.NotFound || state == SignState.Interrupted) {
            Spacer(Modifier.height(10.dp))
            FullWidthPillButton(text = "다시 확인", onClick = onRetry)
        }
    }
}
