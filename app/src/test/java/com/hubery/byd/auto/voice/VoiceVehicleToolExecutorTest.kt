package com.hubery.byd.auto.voice

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceVehicleToolExecutorTest {

    private class FakeBackend(
        private val opResult: VehicleOpResult = VehicleOpResult(true, "执行成功")
    ) : VehicleControlBackend {
        var lastWindow: Pair<WindowTarget, WindowAction>? = null
        var lastSunroof: Pair<SunroofPart, SunroofAction>? = null
        var lastAc: AcControlRequest? = null
        var lastSeat: Triple<SeatTarget, SeatFeature, Int>? = null
        var lastNav: NavPreset? = null
        var lastScope: StatusScope? = null
        var lastDoorLock: Boolean? = null

        override fun controlWindow(target: WindowTarget, action: WindowAction): VehicleOpResult {
            lastWindow = target to action
            return opResult
        }

        override fun controlSunroof(part: SunroofPart, action: SunroofAction): VehicleOpResult {
            lastSunroof = part to action
            return opResult
        }

        override fun controlAc(request: AcControlRequest): VehicleOpResult {
            lastAc = request
            return opResult
        }

        override fun controlSeat(seat: SeatTarget, feature: SeatFeature, level: Int): VehicleOpResult {
            lastSeat = Triple(seat, feature, level)
            return opResult
        }

        override fun navigatePreset(destination: NavPreset): VehicleOpResult {
            lastNav = destination
            return opResult
        }

        override fun queryVehicleStatus(scope: StatusScope): VehicleOpResult {
            lastScope = scope
            return opResult
        }

        override fun controlDoorLock(lock: Boolean): VehicleOpResult {
            lastDoorLock = lock
            return opResult
        }
    }

    @Test
    fun `executes window, sunroof, ac, seat, nav, and status tools`() {
        val backend = FakeBackend(VehicleOpResult(true, "操作完成"))
        val executor = VoiceVehicleToolExecutor(backend)

        val winOutcome = executor.execute(
            VoiceToolCallRequest("c1", "control_window", """{"target":"rear_left","action":"open_full"}"""),
            allowDoorLock = false
        )
        assertTrue(winOutcome.ok)
        assertEquals("c1", winOutcome.output.callId)
        assertEquals(WindowTarget.REAR_LEFT to WindowAction.OPEN_FULL, backend.lastWindow)

        val roofOutcome = executor.execute(
            VoiceToolCallRequest("c2", "control_sunroof", """{"part":"sunshade","action":"open_half"}"""),
            allowDoorLock = false
        )
        assertTrue(roofOutcome.ok)
        assertEquals(SunroofPart.SUNSHADE to SunroofAction.OPEN_HALF, backend.lastSunroof)

        val acOutcome = executor.execute(
            VoiceToolCallRequest("c3", "control_ac", """{"driver_temp":23,"wind_level":3,"cycle_mode":"inner"}"""),
            allowDoorLock = false
        )
        assertTrue(acOutcome.ok)
        assertEquals(23, backend.lastAc?.driverTemp)
        assertEquals(3, backend.lastAc?.windLevel)
        assertEquals("inner", backend.lastAc?.cycleMode)

        val seatOutcome = executor.execute(
            VoiceToolCallRequest("c4", "control_seat", """{"seat":"driver","feature":"ventilation","level":2}"""),
            allowDoorLock = false
        )
        assertTrue(seatOutcome.ok)
        assertEquals(Triple(SeatTarget.DRIVER, SeatFeature.VENTILATION, 2), backend.lastSeat)

        val navOutcome = executor.execute(
            VoiceToolCallRequest("c5", "navigate_preset", """{"destination":"home"}"""),
            allowDoorLock = false
        )
        assertTrue(navOutcome.ok)
        assertEquals(NavPreset.HOME, backend.lastNav)

        val statusOutcome = executor.execute(
            VoiceToolCallRequest("c6", "query_vehicle_status", """{"scope":"ac"}"""),
            allowDoorLock = false
        )
        assertTrue(statusOutcome.ok)
        assertEquals(StatusScope.AC, backend.lastScope)
    }

    @Test
    fun `door lock is blocked when disabled and executed when allowed`() {
        val backend = FakeBackend(VehicleOpResult(true, "已发送全车落锁指令"))
        val executor = VoiceVehicleToolExecutor(backend)

        val denied = executor.execute(
            VoiceToolCallRequest("c1", "control_door_lock", """{"action":"lock"}"""),
            allowDoorLock = false
        )
        assertFalse(denied.ok)
        assertEquals(null, backend.lastDoorLock)
        assertFalse(JSONObject(denied.output.resultText).getBoolean("ok"))

        val allowed = executor.execute(
            VoiceToolCallRequest("c2", "control_door_lock", """{"action":"lock"}"""),
            allowDoorLock = true
        )
        assertTrue(allowed.ok)
        assertEquals(true, backend.lastDoorLock)
    }

    @Test
    fun `end_voice_session marks shouldCloseSessionAfterReply`() {
        val executor = VoiceVehicleToolExecutor(FakeBackend())
        val outcome = executor.execute(
            VoiceToolCallRequest("c9", "end_voice_session", """{"reason":"用户说拜拜"}"""),
            allowDoorLock = false
        )
        assertTrue(outcome.ok)
        assertTrue(outcome.shouldCloseSessionAfterReply)
    }

    @Test
    fun `handles invalid json, empty ac args, unknown tool, and backend failure`() {
        val failingBackend = FakeBackend(VehicleOpResult(false, "车控接口不可用"))
        val executor = VoiceVehicleToolExecutor(failingBackend)

        val badJson = executor.execute(
            VoiceToolCallRequest("c1", "control_window", "{bad"),
            allowDoorLock = false
        )
        assertFalse(badJson.ok)

        val emptyAc = executor.execute(
            VoiceToolCallRequest("c2", "control_ac", "{}"),
            allowDoorLock = false
        )
        assertFalse(emptyAc.ok)

        val unknown = executor.execute(
            VoiceToolCallRequest("c3", "unknown_tool", "{}"),
            allowDoorLock = false
        )
        assertFalse(unknown.ok)

        val unavailable = executor.execute(
            VoiceToolCallRequest("c4", "control_window", """{"target":"driver","action":"open_full"}"""),
            allowDoorLock = false
        )
        assertFalse(unavailable.ok)
        assertTrue(unavailable.output.resultText.contains("车控接口不可用"))
    }
}
