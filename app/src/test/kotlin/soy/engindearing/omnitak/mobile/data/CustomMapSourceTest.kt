package soy.engindearing.omnitak.mobile.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** ATAK's `<customMapSource>` files, as they come in data packages. */
class CustomMapSourceTest {

    private val atak = """
        <?xml version="1.0" encoding="UTF-8"?>
        <customMapSource>
            <name>Team topo</name>
            <minZoom>0</minZoom>
            <maxZoom>17</maxZoom>
            <tileType>png</tileType>
            <url>https://maps.example/topo/{${'$'}z}/{${'$'}x}/{${'$'}y}.png</url>
            <tileUpdate>false</tileUpdate>
            <backgroundColor>#000000</backgroundColor>
        </customMapSource>
    """.trimIndent()

    @Test fun reads_atak_s_map_source() {
        val m = CustomMapSource.parse(atak)!!
        assertEquals("Team topo", m.name)
        assertEquals("https://maps.example/topo/{${'$'}z}/{${'$'}x}/{${'$'}y}.png", m.url)
        assertEquals(0, m.minZoom)
        assertEquals(17, m.maxZoom)
        assertEquals("https://maps.example/topo/{z}/{x}/{y}.png", DeepLinkImport.sanitizeTileUrl(m.url))
    }

    @Test fun a_map_source_needs_its_url() {
        assertNull(CustomMapSource.parse(atak.replace(Regex("<url>.*</url>"), "")))
        assertNull(CustomMapSource.parse("<preferences><url>https://x/{z}/{x}/{y}</url></preferences>"))
        assertNull(CustomMapSource.parse("garbage"))
        assertEquals("Map", CustomMapSource.parse("<customMapSource><url>https://x/{z}/{x}/{y}</url></customMapSource>")!!.name)
    }

    @Test fun only_its_own_elements_count() {
        val nested = "<customMapSource><layers><url>https://evil/{z}/{x}/{y}</url></layers>" +
            "<url>https://good/{z}/{x}/{y}</url></customMapSource>"
        assertEquals("https://good/{z}/{x}/{y}", CustomMapSource.parse(nested)!!.url)
    }
}
