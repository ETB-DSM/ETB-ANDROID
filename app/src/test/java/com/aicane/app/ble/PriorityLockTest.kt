package com.aicane.app.ble

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test

class PriorityLockTest {
    @Test
    fun `저우선 작업은 먼저 기다렸어도 일반 작업 뒤에 실행한다`() = runBlocking {
        val lock = PriorityLock()
        val order = mutableListOf<String>()
        val gate = CompletableDeferred<Unit>()
        launch { lock.withLock { gate.await() } }
        yield()
        launch { lock.withLock(background = true) { order += "ocr" } }
        yield()
        launch { lock.withLock { order += "command" } }
        yield()
        gate.complete(Unit)
        repeat(10) { yield() }
        assertEquals(listOf("command", "ocr"), order)
    }
}
