package com.aicane.app.domain.model

/** 보호자 인증 코드 발송 결과. */
data class GuardianCodeSent(
    /** 코드 유효 시간(초). */
    val expiresInSec: Int,
    /** 다시 받기까지 기다려야 하는 시간(초). */
    val resendAfterSec: Int,
)
