package soy.engindearing.omnitak.mobile.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PlatformLocationProvidersTest {

    @Test
    fun `android 12 and later use the platform fused provider when it is there`() {
        assertEquals(listOf("fused"), PlatformLocationProviders.pick(31, listOf("passive", "gps", "network", "fused")))
        assertEquals(listOf("fused"), PlatformLocationProviders.pick(36, listOf("fused", "gps")))
    }

    @Test
    fun `without a platform fused provider gps and network are used together`() {
        assertEquals(listOf("gps", "network"), PlatformLocationProviders.pick(31, listOf("passive", "network", "gps")))
        assertEquals(listOf("gps", "network"), PlatformLocationProviders.pick(29, listOf("fused", "gps", "network")))
    }

    @Test
    fun `only providers the device has are used`() {
        assertEquals(listOf("gps"), PlatformLocationProviders.pick(28, listOf("gps", "passive")))
        assertEquals(emptyList<String>(), PlatformLocationProviders.pick(30, listOf("passive")))
    }
}
