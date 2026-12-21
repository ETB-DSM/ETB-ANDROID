package com.aicane.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

val AiCaneShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),   // input fields
    small      = RoundedCornerShape(12.dp),
    medium     = RoundedCornerShape(16.dp),  // cards
    large      = RoundedCornerShape(999.dp), // pill buttons
    // Material3 AlertDialog의 기본 모양. 원형 아이콘 버튼은 CircleShape를 직접 쓴다.
    extraLarge = RoundedCornerShape(28.dp),  // dialogs
)
