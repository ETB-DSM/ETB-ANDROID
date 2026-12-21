package com.aicane.app.domain.model

/** 보호자 등록·인증에서 서버가 알려 주는 실패 이유. */
enum class GuardianErrorKind {
    SelfEmail,
    InvalidCode,
    Duplicate,
    LimitExceeded,
    TooManyRequests,
    Other,
}

/** 사용자에게 보여 줄 문구를 담은 보호자 API 실패. 그 외 실패(Other, 네트워크 등)는 화면별 기본 문구를 쓴다. */
class GuardianException(val kind: GuardianErrorKind) : Exception(guardianErrorMessage(kind))

fun guardianErrorMessage(kind: GuardianErrorKind): String = when (kind) {
    GuardianErrorKind.SelfEmail       -> "본인 계정 이메일은 보호자로 등록할 수 없어요."
    GuardianErrorKind.InvalidCode     -> "인증 코드가 맞지 않거나 만료됐어요. 다시 받아 입력해주세요."
    GuardianErrorKind.Duplicate       -> "이미 등록된 보호자 이메일이에요."
    GuardianErrorKind.LimitExceeded   -> "보호자는 최대 5명까지 등록할 수 있어요."
    GuardianErrorKind.TooManyRequests -> "잠시 후 다시 시도해주세요."
    GuardianErrorKind.Other           -> "요청을 처리하지 못했어요."
}
