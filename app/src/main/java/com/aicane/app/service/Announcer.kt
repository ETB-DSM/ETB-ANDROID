package com.aicane.app.service

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** 화면이 꺼져 있어도 들리는 음성 안내. */
@Singleton
class Announcer @Inject constructor(@ApplicationContext context: Context) {
    private var ready = false
    /** 엔진 초기화 전에 요청된 문구 */
    private val pending = mutableListOf<String>()

    private val tts: TextToSpeech = TextToSpeech(context) { status -> onInit(status) }

    @Synchronized
    fun speak(message: String) {
        if (ready) say(message) else pending += message
    }

    @Synchronized
    private fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        tts.language = Locale.KOREAN
        tts.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        ready = true
        pending.forEach(::say)
        pending.clear()
    }

    private fun say(message: String) {
        tts.speak(message, TextToSpeech.QUEUE_ADD, null, message.hashCode().toString())
    }
}
