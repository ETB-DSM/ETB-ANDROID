package com.aicane.app.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.aicane.app.ui.theme.*

/**
 * 숫자 인증번호 입력. 숨은 텍스트 필드 하나에 숫자 키패드를 띄우고 칸별로 그린다.
 * 현재 입력할 칸은 검은 테두리로 표시한다.
 */
@Composable
fun CodeInput(
    value: String,
    onValueChange: (String) -> Unit,
    length: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isError: Boolean = false,
    focusRequester: FocusRequester? = null,
    onDone: () -> Unit = {},
) {
    val requester = focusRequester ?: remember { FocusRequester() }
    BasicTextField(
        value = value,
        onValueChange = { if (enabled) onValueChange(it) },
        enabled = enabled,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = modifier
            .focusRequester(requester)
            .semantics { contentDescription = "인증번호 ${length}자리, ${value.length}자리 입력됨" },
        decorationBox = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                repeat(length) { index ->
                    val char = value.getOrNull(index)
                    val isCurrent = enabled && index == value.length
                    val shape = RoundedCornerShape(8.dp)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                            .clip(shape)
                            .background(if (isCurrent) Canvas else CanvasSoft)
                            .border(
                                width = if (isCurrent || isError) 1.5.dp else 0.dp,
                                color = when {
                                    isError   -> Error
                                    isCurrent -> Ink
                                    else      -> CanvasSoft
                                },
                                shape = shape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = char?.toString() ?: "", style = DisplaySm, color = Ink)
                    }
                }
            }
        },
    )
}
