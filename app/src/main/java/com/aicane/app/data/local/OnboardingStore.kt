package com.aicane.app.data.local

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 계정별 온보딩 완료 표시. 로그아웃(TokenStorage.clearAll) 후에도 남도록 별도 저장소에 둔다.
 * 민감 정보가 아니므로(사용자 ID와 완료 여부) 일반 SharedPreferences를 쓴다.
 */
@Singleton
class OnboardingStore @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("aicane_onboarding", Context.MODE_PRIVATE)

    fun isDone(userId: String): Boolean = prefs.getBoolean(userId, false)

    fun markDone(userId: String) = prefs.edit().putBoolean(userId, true).apply()
}
