package soy.engindearing.omnitak.mobile.data.uas

/**
 * Operator's chosen cruise altitude — what "fly here" and new waypoints
 * use. Held by [soy.engindearing.omnitak.mobile.domain.UASManager],
 * editable from the UAS altitude pill in the map HUD.
 *
 * AGL is the operator default — most pilots think in "X meters above my
 * takeoff point" and that's what the cruise slider in QGC/DJI Pilot
 * shows. MSL is exposed for advanced ops (search-and-rescue often plans
 * in MSL because terrain matters more than home position).
 */
enum class AltFrame { AGL, MSL }

data class CruiseAltitude(
    val meters: Double = 80.0,  // sensible default if no telemetry yet
    val frame: AltFrame = AltFrame.AGL,
) {
    /** Project this altitude to an MSL value the autopilot can accept.
     *  Needs the drone's current home/MSL ref for AGL → MSL math. */
    fun toMsl(homeAltMsl: Double): Double = when (frame) {
        AltFrame.MSL -> meters
        AltFrame.AGL -> homeAltMsl + meters
    }

    /**
     * [toMsl] for a vehicle that may not have reported its altitude yet (#280). An MSL altitude
     * needs no reference. An AGL one is counted from the vehicle's own altitude above sea level,
     * so with none ([homeAltMsl] null) there is no honest number and this is null: "80 m AGL"
     * must not become 80 m above sea level, which at a site above sea level is under the ground.
     * A reported altitude of 0.0 is a real one (a vehicle at sea level), not a missing one.
     */
    fun toMslOrNull(homeAltMsl: Double?): Double? = when (frame) {
        AltFrame.MSL -> meters
        AltFrame.AGL -> homeAltMsl?.let { it + meters }
    }
}
