package com.aicane.app.navigation

/** 안내 · 간판 판단에 쓸 수 있는 위치인지. */
object LocationQuality {
    private const val MAX_AGE_MS = 10_000L
    private const val MAX_ACCURACY_M = 30f

    fun isValid(ageMs: Long, accuracyM: Float?): Boolean =
        ageMs <= MAX_AGE_MS && accuracyM != null && accuracyM <= MAX_ACCURACY_M
}
