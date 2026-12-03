package soy.engindearing.omnitak.mobile.domain

import io.dronefleet.mavlink.common.MavCmd
import io.dronefleet.mavlink.minimal.MavAutopilot
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import soy.engindearing.omnitak.mobile.data.uas.AltFrame
import soy.engindearing.omnitak.mobile.data.uas.CruiseAltitude
import soy.engindearing.omnitak.mobile.data.uas.DroneState
import soy.engindearing.omnitak.mobile.data.uas.MavlinkConnection
import soy.engindearing.omnitak.mobile.data.uas.MissionPhase
import soy.engindearing.omnitak.mobile.data.uas.TerrainSampler
import soy.engindearing.omnitak.mobile.data.uas.Waypoint
import java.util.Collections

/**
 * #280: mission upload, rehearsal, survey, circle and orbit counted the operator's cruise altitude from
 * 0 m MSL while the vehicle had not reported its altitude. The cruise altitude is above the vehicle (AGL) by
 * default, so "80 m" went out as 80 m above sea level, which at a site above sea level is under the ground.
 * They refuse now, the way fly-here does, and send nothing. And the CoT position of a vehicle with no
 * altitude says "unknown" instead of "sea level".
 */
class UASManagerCruiseAltitudeTest {

    /** The link the manager talks to, recording what is sent on it. Nothing leaves the process. */
    private class RecordingLink : MavlinkConnection() {
        class Command(val command: MavCmd, val p1: Float, val p5: Float, val p6: Float, val p7: Float)

        val commands = Collections.synchronizedList(mutableListOf<Command>())
        val uploads = Collections.synchronizedList(mutableListOf<List<Waypoint>>())
        val messages = Collections.synchronizedList(mutableListOf<Any>())

        override suspend fun sendCommand(
            command: MavCmd,
            p1: Float, p2: Float, p3: Float, p4: Float,
            p5: Float, p6: Float, p7: Float,
        ) {
            commands += Command(command, p1, p5, p6, p7)
        }

        override suspend fun send(payload: Any) {
            messages += payload
        }

        override suspend fun uploadMission(
            waypoints: List<Waypoint>,
            perItemTimeoutMs: Long,
            ackTimeoutMs: Long,
        ): Boolean {
            uploads += waypoints
            return true
        }

        val sentNothing: Boolean get() = commands.isEmpty() && uploads.isEmpty() && messages.isEmpty()
    }

    /** Stands in for the tile feed and counts how often it was asked. */
    private class StubTerrain(private val meters: Double?) : TerrainSampler() {
        var asked = 0
        override suspend fun sampleMeters(latDeg: Double, lonDeg: Double): Double? {
            asked++
            return meters
        }

        override suspend fun sample(latDeg: Double, lonDeg: Double): TerrainSampler.Sample? {
            asked++
            return meters?.let { TerrainSampler.Sample(it, zoomUsed = 12) }
        }
    }

    private class Rig(val uas: UASManager, val link: RecordingLink, val terrain: StubTerrain)

    /** A manager on a PX4 link that has just sent a heartbeat. [mslMeters] null is a vehicle that has not yet sent its position. */
    private fun rig(mslMeters: Double?, terrainMeters: Double? = 100.0): Rig {
        val link = RecordingLink().apply {
            injectStateUpdate {
                it.copy(
                    lastHeartbeat = System.currentTimeMillis(),
                    autopilot = MavAutopilot.MAV_AUTOPILOT_PX4.name,
                    altMslMeters = mslMeters,
                )
            }
        }
        val terrain = StubTerrain(terrainMeters)
        return Rig(UASManager(sendCoT = { true }, terrain = terrain, mavlink = link), link, terrain)
    }

    // The default cruise altitude is 80 m above the vehicle.
    private val home = 250.0
    private val cruiseMsl = 330.0

    private fun Rig.draw(vararg altitudes: Double) {
        altitudes.forEachIndexed { i, alt -> uas.missionStore.addWaypoint(47.0 + i * 0.001, -117.0, alt) }
    }

    // ------------------------------------------------------- the cruise altitude

    @Test fun anAglCruiseAltitudeNeedsTheVehiclesAltitude() {
        val agl = CruiseAltitude(80.0, AltFrame.AGL)
        assertNull(agl.toMslOrNull(null))
        assertEquals(330.0, agl.toMslOrNull(250.0)!!, 0.0)
        // Sea level is a real altitude: a vehicle on a beach reports 0 and that is not "unknown".
        assertEquals(80.0, agl.toMslOrNull(0.0)!!, 0.0)
    }

    @Test fun anMslCruiseAltitudeNeedsNothing() {
        val msl = CruiseAltitude(120.0, AltFrame.MSL)
        assertEquals(120.0, msl.toMslOrNull(null)!!, 0.0)
        assertEquals(120.0, msl.toMslOrNull(250.0)!!, 0.0)
    }

    @Test fun theManagerCountsFromWhatTheVehicleReported() {
        assertNull(rig(mslMeters = null).uas.cruiseMslOrNull())
        assertEquals(cruiseMsl, rig(mslMeters = home).uas.cruiseMslOrNull()!!, 0.0)
    }

    // ------------------------------------------------------------ fly here (as it was)

    @Test fun flyHereRefusesWithoutAnAltitude() = runBlocking {
        val r = rig(mslMeters = null)
        assertEquals(UASManager.FlyHereResult.NoGpsFix, r.uas.flyTo(47.0, -117.0))
        assertTrue(r.link.sentNothing)
    }

    // ------------------------------------------------------------ mission upload

    @Test fun uploadRefusesWithoutAnAltitudeAndLeavesTheDraftToUploadLater() = runBlocking {
        val r = rig(mslMeters = null)
        r.draw(0.0, 0.0)
        val draft = r.uas.missionStore.state.value

        val result = r.uas.uploadAndStartMission()

        assertEquals(UASManager.CruiseCommandResult.NoGpsFix, result)
        assertTrue("nothing went out", r.link.sentNothing)
        assertEquals("the draft is as it was: same waypoints, still a draft", draft, r.uas.missionStore.state.value)
        assertTrue("the Upload button is still there", r.uas.missionStore.state.value.canUpload)
    }

    @Test fun uploadCountsTheCruiseAltitudeFromTheVehicleAndKeepsAnAltitudeThatWasSet() = runBlocking {
        val r = rig(mslMeters = home)
        r.draw(0.0, 400.0)

        val result = r.uas.uploadAndStartMission()

        assertEquals(UASManager.CruiseCommandResult.Sent, result)
        assertEquals(listOf(cruiseMsl, 400.0), r.link.uploads.single().map { it.altMslMeters })
        assertEquals(MavCmd.MAV_CMD_MISSION_START, r.link.commands.last().command)
        assertEquals(MissionPhase.STARTED, r.uas.missionStore.state.value.phase)
    }

    @Test fun uploadOfAnEmptyDraftIsNotRefusedAndSendsNothing() = runBlocking {
        val r = rig(mslMeters = null)
        assertEquals(UASManager.CruiseCommandResult.Sent, r.uas.uploadAndStartMission())
        assertTrue(r.link.sentNothing)
    }

    // ------------------------------------------------------------ rehearsal

    @Test fun rehearsalRefusesWithoutAnAltitudeAndDoesNotAskTerrain() = runBlocking {
        val r = rig(mslMeters = null)
        r.draw(0.0, 0.0)

        assertNull(r.uas.rehearseCurrentMission())

        assertEquals("no tile fetches for a rehearsal that cannot be worked out", 0, r.terrain.asked)
        assertTrue(r.link.sentNothing)
    }

    @Test fun rehearsalPlansFromTheVehiclesAltitude() = runBlocking {
        val r = rig(mslMeters = home, terrainMeters = 100.0)
        r.draw(0.0, 0.0)

        val result = r.uas.rehearseCurrentMission()

        assertNotNull(result)
        assertEquals(cruiseMsl, result!!.samples.first().plannedAltMsl, 0.0)
        assertEquals(230.0, result.worstClearance!!, 0.0)
    }

    // ------------------------------------------------------------ survey

    @Test fun surveyRefusesWithoutAnAltitudeAndKeepsTheOperatorsDraft() = runBlocking {
        val r = rig(mslMeters = null)
        r.draw(0.0)
        val draft = r.uas.missionStore.state.value

        val result = r.uas.uploadSurveyMission(47.0, -117.0)

        assertEquals(UASManager.CruiseCommandResult.NoGpsFix, result)
        assertTrue(r.link.sentNothing)
        assertEquals("the draft is not cleared for a survey that was refused", draft, r.uas.missionStore.state.value)
    }

    @Test fun surveyFliesTheCruiseAltitudeAboveTheVehicle() = runBlocking {
        val r = rig(mslMeters = home)

        val result = r.uas.uploadSurveyMission(47.0, -117.0)

        assertEquals(UASManager.CruiseCommandResult.Sent, result)
        val sent = r.link.uploads.single()
        assertEquals("7 sweep lines of 2 waypoints", 14, sent.size)
        assertTrue("every leg at $cruiseMsl: ${sent.map { it.altMslMeters }}", sent.all { it.altMslMeters == cruiseMsl })
        assertEquals(MavCmd.MAV_CMD_MISSION_START, r.link.commands.last().command)
    }

    // ------------------------------------------------------------ circle

    @Test fun circleRefusesWithoutAnAltitudeAndKeepsTheOperatorsDraft() = runBlocking {
        val r = rig(mslMeters = null)
        r.draw(0.0, 0.0)
        val draft = r.uas.missionStore.state.value

        val result = r.uas.uploadCircleMission(47.0, -117.0)

        assertEquals(UASManager.CruiseCommandResult.NoGpsFix, result)
        assertTrue(r.link.sentNothing)
        assertEquals(draft, r.uas.missionStore.state.value)
    }

    @Test fun circleFliesTheCruiseAltitudeAboveTheVehicle() = runBlocking {
        val r = rig(mslMeters = home)

        val result = r.uas.uploadCircleMission(47.0, -117.0)

        assertEquals(UASManager.CruiseCommandResult.Sent, result)
        val sent = r.link.uploads.single()
        assertEquals(12, sent.size)
        assertTrue("every point at $cruiseMsl: ${sent.map { it.altMslMeters }}", sent.all { it.altMslMeters == cruiseMsl })
    }

    // ------------------------------------------------------------ orbit

    @Test fun orbitRefusesWithoutAnAltitudeAndSendsNothing() = runBlocking {
        val r = rig(mslMeters = null)

        assertEquals(UASManager.CruiseCommandResult.NoGpsFix, r.uas.orbitPoint(47.0, -117.0))

        assertTrue(r.link.sentNothing)
    }

    @Test fun orbitFliesTheCruiseAltitudeAboveTheVehicle() = runBlocking {
        val r = rig(mslMeters = home)

        assertEquals(UASManager.CruiseCommandResult.Sent, r.uas.orbitPoint(47.0, -117.0, radiusMeters = 60f))

        val orbit = r.link.commands.single()
        assertEquals(MavCmd.MAV_CMD_DO_ORBIT, orbit.command)
        assertEquals(60f, orbit.p1, 0f)
        assertEquals(47.0f, orbit.p5, 0f)
        assertEquals(-117.0f, orbit.p6, 0f)
        assertEquals(cruiseMsl.toFloat(), orbit.p7, 0f)
    }

    // ------------------------------------------- an MSL cruise altitude needs no reference

    @Test fun anMslCruiseAltitudeStillGoesOutBeforeTheVehicleHasReportedOne() = runBlocking {
        // 120 m MSL is 120 m MSL whatever the vehicle says: it never counted from sea level, so it is not refused.
        val r = rig(mslMeters = null)
        r.uas.setCruiseAltitude(120.0, AltFrame.MSL)

        assertEquals(UASManager.CruiseCommandResult.Sent, r.uas.orbitPoint(47.0, -117.0))
        assertEquals(120f, r.link.commands.single().p7, 0f)

        r.draw(0.0)
        assertNotNull(r.uas.rehearseCurrentMission())
    }

    // ------------------------------------------------------------ the CoT position

    private val noAltitude = DroneState(latDeg = 47.0, lonDeg = -117.0)

    @Test fun aPositionWithNoAltitudeSaysUnknownNotSeaLevel() {
        val xml = rig(mslMeters = null).uas.pliEvent(noAltitude)

        assertTrue(xml, xml.contains("hae=\"9999999.0\""))
        assertFalse("not sea level: $xml", xml.contains("hae=\"0.0\""))
    }

    @Test fun aPositionWithAnAltitudeCarriesIt() {
        val xml = rig(mslMeters = null).uas.pliEvent(noAltitude.copy(altMslMeters = 250.0))

        assertTrue(xml, xml.contains("hae=\"250.0\""))
    }

    @Test fun anAltitudeOfZeroIsSeaLevelNotUnknown() {
        val xml = rig(mslMeters = null).uas.pliEvent(noAltitude.copy(altMslMeters = 0.0))

        assertTrue(xml, xml.contains("hae=\"0.0\""))
    }

    @Test fun theRunningPumpSendsTheUnknownMarkerUntilAnAltitudeArrives() = runBlocking {
        val sent = Collections.synchronizedList(mutableListOf<String>())
        val link = RecordingLink()
        val uas = UASManager(sendCoT = { sent += it; true }, terrain = StubTerrain(null), mavlink = link)
        try {
            // A real (UDP) link to nowhere: the pump reads the link's state, which is what is set below.
            uas.connect("127.0.0.1", 9)
            link.injectStateUpdate { it.copy(latDeg = 47.0, lonDeg = -117.0) }
            withTimeout(5_000) { while (sent.isEmpty()) delay(20) }
            assertTrue(sent.first(), sent.first().contains("hae=\"9999999.0\""))
        } finally {
            uas.disconnect()
        }
    }
}
