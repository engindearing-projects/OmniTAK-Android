package soy.engindearing.omnitak.mobile.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A data package's manifest, read as ATAK reads it (ATAK-CIV's MissionPackageManifest,
 * MissionPackageConfiguration and MissionPackageContent).
 */
class DataPackageManifestTest {

    /** As ATAK writes one (Simple XML, three-space indents) for a package with a marker and a KML. */
    private val atakManifest = """
        <MissionPackageManifest version="2">
           <Configuration>
              <Parameter name="uid" value="8f7a3c1e-6b2d-4e90-a1f3-5c7d9e0b2a46"/>
              <Parameter name="name" value="Recon"/>
              <Parameter name="onReceiveDelete" value="true"/>
           </Configuration>
           <Contents>
              <Content ignore="false" zipEntry="1d2e3f40-5a6b/1d2e3f40-5a6b.cot">
                 <Parameter name="uid" value="1d2e3f40-5a6b"/>
              </Content>
              <Content ignore="false" zipEntry="a1b2c3d4/area.kml">
                 <Parameter name="contentType" value="KML"/>
                 <Parameter name="visible" value="true"/>
              </Content>
              <Content ignore="true" zipEntry="a1b2c3d4/draft.kml"/>
              <Content ignore="false" zipEntry="e5f6/route.xml">
                 <Parameter name="isCoT" value="true"/>
              </Content>
           </Contents>
        </MissionPackageManifest>
    """.trimIndent()

    @Test fun reads_atak_s_manifest() {
        val m = DataPackageManifest.parse(atakManifest)!!
        assertEquals("8f7a3c1e-6b2d-4e90-a1f3-5c7d9e0b2a46", m.uid)
        assertEquals("Recon", m.name)
        assertTrue(m.onReceiveImport)
        assertTrue(m.onReceiveDelete)
        assertEquals(
            listOf("1d2e3f40-5a6b/1d2e3f40-5a6b.cot", "a1b2c3d4/area.kml", "a1b2c3d4/draft.kml", "e5f6/route.xml"),
            m.contents.map { it.zipEntry },
        )
        assertEquals(listOf(false, false, true, false), m.contents.map { it.ignore })
        assertEquals("KML", m.contents[1].parameters["contentType"])
        // The configuration's parameters are not the contents', and the other way round.
        assertNull(m.contents[0].parameters["name"])
    }

    @Test fun cot_is_named_cot_or_marked_cot() {
        val m = DataPackageManifest.parse(atakManifest)!!
        assertEquals(listOf(true, false, false, true), m.contents.map { it.isCoT })
    }

    @Test fun atak_s_defaults_and_its_booleans() {
        val bare = DataPackageManifest.parse("<MissionPackageManifest version=\"2\"/>")!!
        assertTrue("onReceiveImport is true unless it says otherwise", bare.onReceiveImport)
        assertFalse(bare.onReceiveDelete)
        assertTrue(bare.contents.isEmpty())
        fun import(value: String) = DataPackageManifest.parse(
            "<MissionPackageManifest><Configuration><Parameter name=\"onReceiveImport\" value=\"$value\"/>" +
                "</Configuration></MissionPackageManifest>",
        )!!.onReceiveImport
        // Boolean.parseBoolean, as ATAK: "true" in any case, anything else is false.
        assertTrue(import("TRUE"))
        assertFalse(import("false"))
        assertFalse(import("yes"))
        assertFalse(import(""))
    }

    @Test fun anything_else_is_not_a_manifest() {
        assertNull(DataPackageManifest.parse("<preferences/>"))
        assertNull(DataPackageManifest.parse("not xml at all"))
        assertNull(DataPackageManifest.parse(""))
    }

    @Test fun the_manifest_is_found_by_its_place_in_the_zip() {
        assertTrue(DataPackageManifest.isManifestEntry("MANIFEST/manifest.xml"))
        assertTrue(DataPackageManifest.isManifestEntry("manifest/MANIFEST.XML"))
        assertFalse(DataPackageManifest.isManifestEntry("x/MANIFEST/manifest.xml"))
        assertFalse(DataPackageManifest.isManifestEntry("manifest.xml"))
    }
}
