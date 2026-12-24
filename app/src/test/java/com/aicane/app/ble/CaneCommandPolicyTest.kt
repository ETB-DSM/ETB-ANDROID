package com.aicane.app.ble

import com.aicane.app.domain.model.NavigationAction
import com.aicane.app.domain.model.NavigationGuidance
import com.aicane.app.domain.model.TurnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaneCommandPolicyTest {

    private val turnA = "37.001000,127.000000"
    private val turnB = "37.002000,127.000000"

    private fun g(action: NavigationAction, key: String? = turnA) = NavigationGuidance(
        action = action,
        distanceToDest = 100.0,
        nextTurnType = TurnType.LEFT,
        distanceToNextTurn = 10.0,
        nextTurnKey = key,
    )

    @Test
    fun `안내 동작을 지팡이 명령으로 매핑한다`() {
        assertEquals(CaneCommand.PREP_LEFT, CaneCommandPolicy().decide(g(NavigationAction.PREPARE_LEFT)))
        assertEquals(CaneCommand.PREP_RIGHT, CaneCommandPolicy().decide(g(NavigationAction.PREPARE_RIGHT)))
        assertEquals(CaneCommand.LEFT, CaneCommandPolicy().decide(g(NavigationAction.LEFT)))
        assertEquals(CaneCommand.RIGHT, CaneCommandPolicy().decide(g(NavigationAction.RIGHT)))
        assertEquals(CaneCommand.STOP, CaneCommandPolicy().decide(g(NavigationAction.ARRIVED)))
        assertNull(CaneCommandPolicy().decide(g(NavigationAction.REROUTE)))
    }

    @Test
    fun `출발 직진은 한 번만 보내고 평상시 직진은 보내지 않는다`() {
        val policy = CaneCommandPolicy()
        assertEquals(CaneCommand.STRAIGHT, policy.decide(g(NavigationAction.STRAIGHT, key = null)))
        assertNull(policy.decide(g(NavigationAction.STRAIGHT, key = null)))
    }

    @Test
    fun `출발이 회전 구간이면 나중에 직진을 보내지 않는다`() {
        val policy = CaneCommandPolicy()
        policy.decide(g(NavigationAction.PREPARE_LEFT))
        assertNull(policy.decide(g(NavigationAction.STRAIGHT)))
    }

    @Test
    fun `차단된 회전은 다시 판단한다`() {
        val policy = CaneCommandPolicy()
        assertEquals(CaneCommand.LEFT, policy.decide(g(NavigationAction.LEFT)))
        policy.forget(CaneCommand.LEFT, turnA)
        assertEquals(CaneCommand.LEFT, policy.decide(g(NavigationAction.LEFT)))
    }

    @Test
    fun `같은 회전 지점에서 준비 명령은 한 번만 보낸다`() {
        val policy = CaneCommandPolicy()
        assertEquals(CaneCommand.PREP_LEFT, policy.decide(g(NavigationAction.PREPARE_LEFT)))
        assertNull(policy.decide(g(NavigationAction.PREPARE_LEFT)))
        assertNull(policy.decide(g(NavigationAction.PREPARE_LEFT)))
    }

    @Test
    fun `준비 후 회전은 각 1회 보내고 회전 후 준비로 역행하지 않는다`() {
        val policy = CaneCommandPolicy()
        assertEquals(CaneCommand.PREP_LEFT, policy.decide(g(NavigationAction.PREPARE_LEFT)))
        assertEquals(CaneCommand.LEFT, policy.decide(g(NavigationAction.LEFT)))
        assertNull(policy.decide(g(NavigationAction.LEFT)))
        // GPS 흔들림으로 5m 경계 밖으로 나가도 준비 명령을 다시 보내지 않는다.
        assertNull(policy.decide(g(NavigationAction.PREPARE_LEFT)))
    }

    @Test
    fun `준비 구간 없이 5m 안으로 들어와도 회전 명령을 보낸다`() {
        val policy = CaneCommandPolicy()
        assertEquals(CaneCommand.RIGHT, policy.decide(g(NavigationAction.RIGHT)))
    }

    @Test
    fun `준비 구간 사이 직진이 끼어도 준비 명령을 반복하지 않는다`() {
        val policy = CaneCommandPolicy()
        assertEquals(CaneCommand.PREP_LEFT, policy.decide(g(NavigationAction.PREPARE_LEFT)))
        assertNull(policy.decide(g(NavigationAction.STRAIGHT)))
        assertNull(policy.decide(g(NavigationAction.PREPARE_LEFT)))
    }

    @Test
    fun `회전 직후 직진은 한 번만 보낸다`() {
        val policy = CaneCommandPolicy()
        policy.decide(g(NavigationAction.LEFT))
        assertEquals(CaneCommand.STRAIGHT, policy.decide(g(NavigationAction.STRAIGHT, key = turnB)))
        assertNull(policy.decide(g(NavigationAction.STRAIGHT, key = turnB)))
    }

    @Test
    fun `회전 지점이 바뀌면 새 회전으로 보고 준비 명령을 다시 보낸다`() {
        val policy = CaneCommandPolicy()
        policy.decide(g(NavigationAction.PREPARE_LEFT, key = turnA))
        policy.decide(g(NavigationAction.LEFT, key = turnA))
        assertEquals(CaneCommand.PREP_LEFT, policy.decide(g(NavigationAction.PREPARE_LEFT, key = turnB)))
        assertEquals(CaneCommand.LEFT, policy.decide(g(NavigationAction.LEFT, key = turnB)))
    }

    @Test
    fun `회전 지점 키가 없으면 직전 명령과 같을 때만 생략한다`() {
        val policy = CaneCommandPolicy()
        assertEquals(CaneCommand.PREP_RIGHT, policy.decide(g(NavigationAction.PREPARE_RIGHT, key = null)))
        assertNull(policy.decide(g(NavigationAction.PREPARE_RIGHT, key = null)))
        assertEquals(CaneCommand.RIGHT, policy.decide(g(NavigationAction.RIGHT, key = null)))
    }

    @Test
    fun `STOP은 연속으로 보내지 않는다`() {
        val policy = CaneCommandPolicy()
        assertEquals(CaneCommand.STOP, policy.decide(g(NavigationAction.ARRIVED)))
        assertNull(policy.decide(g(NavigationAction.ARRIVED)))
        assertFalse(policy.claimStop())
    }

    @Test
    fun `reset 후에는 같은 회전 지점도 다시 보내고 STOP도 다시 보낸다`() {
        val policy = CaneCommandPolicy()
        policy.decide(g(NavigationAction.PREPARE_LEFT))
        assertTrue(policy.claimStop())
        policy.reset()
        assertTrue(policy.claimStop())
        assertEquals(CaneCommand.PREP_LEFT, policy.decide(g(NavigationAction.PREPARE_LEFT)))
    }
}
