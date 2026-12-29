package com.vzone.pachinko.telemetry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryEngineTest {

    @Test
    fun wireframeGeometryAnd3DCameraProjectionAreValid() {
        assertTrue("Cabinet edges must be rich CAD wireframe", TelemetryWireframeGeometry.cabinetEdges.size >= 140)
        assertEquals("Regular icosahedron has exactly 30 edges", 30, TelemetryWireframeGeometry.icosahedronEdges.size)
        assertEquals("Regular octahedron has exactly 12 edges", 12, TelemetryWireframeGeometry.octahedronEdges.size)
        assertEquals("Spatial node network has 26 nodes", 26, TelemetryWireframeGeometry.spatialNodes.size)
        assertEquals("Event horizon torus has 720 particles", 720, TelemetryWireframeGeometry.horizonParticles.size)

        val cam = TelemetryCamera3D()
        cam.configure(
            eyeX = -0.35f, eyeY = 0.28f, eyeZ = 1.05f,
            targetX = 0f, targetY = 0.24f, targetZ = 0f,
            fovVerticalDeg = 46f,
            viewportWidth = 1080f,
            viewportHeight = 2400f
        )
        val out = FloatArray(4)
        assertTrue("Playfield center must project in front of camera", cam.project(0f, 0.27f, 0f, out))
        assertTrue("Projected X must stay on screen", out[0] in 100f..980f)
        assertTrue("Projected Y must stay on screen", out[1] in 200f..2200f)
        assertTrue("Depth must be positive", out[2] > 0.5f)
        assertFalse("Point behind camera must be clipped", cam.project(-0.35f, 0.28f, 1.50f, out))
    }

    @Test
    fun fullSixActDemoShowcaseCompletesCleanlyFromCabinetToHorizonRushAndBridgeSync() {
        val engine = TelemetryDiveEngine(seed = 0x1234L)
        assertEquals(TelemetryAct.CABINET_IDLE, engine.snapshot().act)

        // 1. Trigger Demo Showcase -> enters REACH_NODE_DIVE
        engine.triggerDemoShowcase()
        assertEquals(TelemetryAct.REACH_NODE_DIVE, engine.snapshot().act)

        var sawNodePing = false
        var sawDoubling = false
        var sawStatic = false
        var sawSilenceFreeze = false
        var sawConduit = false
        var sawRushSlam = false
        var sawHorizon = false
        var sawBridge = false
        var sawBridgeStep15 = false

        // Step through Dive -> Doubling -> Static -> Silence -> Conduit -> RUSH Horizon!
        for (frame in 0 until 1200) {
            val trig = engine.step(1f / 60f, currentCredits = 300, frameAttackerEntries = if (frame % 15 == 0) 1 else 0)
            if (trig.nodePingProgress >= 0f) sawNodePing = true
            if (trig.doublingStep > 0) sawDoubling = true
            if (trig.staticBurstIntensity > 0f) sawStatic = true
            if (trig.bgmMode == 4) sawSilenceFreeze = true
            if (trig.conduitWhooshDepth >= 0f) sawConduit = true
            if (trig.rushSlamFired) sawRushSlam = true
            if (engine.snapshot().act == TelemetryAct.HORIZON_RUSH) {
                sawHorizon = true
                break
            }
        }
        assertTrue("Must emit rising sonar node pings during dive", sawNodePing)
        assertTrue("Must emit doubling sub-bass pulses", sawDoubling)
        assertTrue("Must emit static databend bursts", sawStatic)
        assertTrue("Must hit dead-silent blackout freeze before conduit", sawSilenceFreeze)
        assertTrue("Must emit conduit portal whooshes", sawConduit)
        assertTrue("Must emit RUSH slam at end of conduit", sawRushSlam)
        assertTrue("Must arrive at HORIZON_RUSH (事象地平)", sawHorizon)
        assertEquals(TelemetryDiveEngine.RUSH_MAX_SPINS, engine.snapshot().rushSpinsLeft)

        // 2. Trigger Demo Showcase inside HORIZON_RUSH -> enters BRIDGE_SYNC_REACH (15 steps) -> loops to DOUBLING!
        engine.triggerDemoShowcase()
        assertEquals(TelemetryAct.BRIDGE_SYNC_REACH, engine.snapshot().act)
        for (frame in 0 until 300) {
            val trig = engine.step(1f / 60f, currentCredits = 1800)
            if (trig.bridgeSyncStep > 0) sawBridge = true
            if (trig.bridgeSyncStep == 15) sawBridgeStep15 = true
            if (engine.snapshot().act == TelemetryAct.DOUBLING_STATIC_JACKPOT) break
        }
        assertTrue("Bridge Sync must emit rhythmic steps", sawBridge)
        assertTrue("Bridge Sync must complete 15/15 steps", sawBridgeStep15)
        assertEquals(TelemetryAct.DOUBLING_STATIC_JACKPOT, engine.snapshot().act)
        assertEquals(2, engine.snapshot().rushChain)
    }

    @Test
    fun pinImpactsUpdateHexagonalScatterRadarCleanly() {
        val engine = TelemetryDiveEngine(seed = 42L)
        val before = engine.scatterSectors.copyOf()
        engine.recordPinImpact(-0.12f, 0.40f, 2.4f) // Sector 0 (Upper-Left)
        engine.recordPinImpact(+0.14f, 0.14f, 2.4f) // Sector 5 (Lower-Right)
        assertTrue("Sector 0 must rise on upper-left hit", engine.scatterSectors[0] > before[0])
        assertTrue("Sector 5 must rise on lower-right hit", engine.scatterSectors[5] > before[5])
    }
}
