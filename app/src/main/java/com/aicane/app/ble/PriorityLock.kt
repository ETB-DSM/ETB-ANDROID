package com.aicane.app.ble

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex

/**
 * GATT 작업 직렬화 잠금. `background` 작업(OCR Read)은 일반 작업(방향 명령 · SOS)이 기다리는 동안 양보한다.
 */
class PriorityLock {
    private val mutex = Mutex()
    private val waiting = MutableStateFlow(0)

    suspend fun <T> withLock(background: Boolean = false, block: suspend () -> T): T {
        if (background) {
            while (true) {
                waiting.first { it == 0 }
                mutex.lock()
                if (waiting.value == 0) break
                mutex.unlock()
            }
        } else {
            waiting.update { it + 1 }
            try {
                mutex.lock()
            } finally {
                waiting.update { it - 1 }
            }
        }
        return try {
            block()
        } finally {
            mutex.unlock()
        }
    }
}
