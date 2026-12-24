package com.aicane.app.data.local

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** 서버에 목적지 수정 API가 없어, 길안내 시작 때 입력한 간판 문구를 폰에 저장한다. */
@Singleton
class TargetTextStore @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("target_text", Context.MODE_PRIVATE)

    fun get(destinationId: String): String? = prefs.getString(destinationId, null)

    fun save(destinationId: String, text: String) = prefs.edit().putString(destinationId, text).apply()
}
