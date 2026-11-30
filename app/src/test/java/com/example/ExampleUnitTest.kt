package com.example

import com.example.engine.EvPhysicsEngine
import com.example.engine.TrackSpline
import com.example.input.CanInputManager
import com.example.model.PhysicsMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun `candump line parses switchgear frame into steering and camera inputs`() {
        val manager = CanInputManager()
        val out = CanInputManager.FrameInput()

        // Default profile binds steerLeft to 0x691 B0 bit0 (0x01)
        manager.processCandumpLine("vcan0  691   [8]  01 01 05 02 07 00 00 00")
        manager.sampleFrameInput(autoAccelerate = true, out = out)
        assertEquals(-1f, out.steer, 0.001f)
        assertTrue(out.throttle > 0.5f)

        // Release steerLeft, activate steerRight (0x691 B0 bit1 = 0x02)
        manager.processCandumpLine("vcan0  691   [8]  02 00 00 00 00 00 00 00")
        manager.sampleFrameInput(autoAccelerate = true, out = out)
        assertEquals(1f, out.steer, 0.001f)

        // Trigger Cruise/R camera toggle (0x353 B1 bit2 = 0x04)
        manager.processCandumpLine("vcan0  353   [8]  00 04 00 00 00 00 00 00")
        assertTrue(manager.consumeCameraToggle())
    }

    @Test
    fun `ev physics accelerates smoothly and engages regen under braking`() {
        val engine = EvPhysicsEngine()
        val input = CanInputManager.FrameInput(throttle = 1.0f, brake = 0f, boost = false)
        repeat(60) {
            engine.step(1f / 60f, input, PhysicsMode.ARCADE, endlessHighwayMode = true, speedMultiplier = 1f)
        }
        assertTrue("Scooter should accelerate cleanly", engine.speedMps > 10f)
        assertTrue("Motor power should be positive", engine.evPowerRatio > 0f)

        val brakeInput = CanInputManager.FrameInput(throttle = 0f, brake = 1.0f, boost = false)
        val speedBeforeBrake = engine.speedMps
        repeat(20) {
            engine.step(1f / 60f, brakeInput, PhysicsMode.REALISTIC, endlessHighwayMode = true, speedMultiplier = 1f)
        }
        assertTrue("Braking should reduce speed", engine.speedMps < speedBeforeBrake)
        assertTrue("Regen bar should read negative during braking", engine.evPowerRatio < 0f)
    }

    @Test
    fun `time attack spline generates valid closed loop and checkpoints`() {
        val spline = TrackSpline()
        val proj = TrackSpline.ProjectionResult()
        assertTrue(spline.totalLength > 500f)
        assertEquals(TrackSpline.CHECKPOINT_COUNT, spline.checkpointSampleIndices.size)
        spline.project(spline.posX[0], spline.posZ[0], 0, proj)
        assertEquals(0, proj.nearestIndex)
        assertEquals(0f, proj.lateralOffset, 0.05f)
    }
}
