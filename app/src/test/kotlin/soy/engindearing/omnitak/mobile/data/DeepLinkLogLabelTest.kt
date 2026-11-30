package soy.engindearing.omnitak.mobile.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * A server that came from a link is logged by name and address only. The link carries the
 * enrollment token (or a connect password), and the device log ends up in bug reports.
 */
class DeepLinkLogLabelTest {

    private val cfg = ImportedServerConfig(
        name = "Team Server",
        host = "tak.example.com",
        port = 8089,
        useTLS = true,
        username = "alpha",
        password = "s3cret-one-time-token",
        callsign = "ALPHA-1",
    )

    @Test fun the_label_is_the_name_and_address() {
        assertEquals("'Team Server' (tak.example.com:8089)", DeepLinkImport.logLabel(cfg))
    }

    @Test fun the_label_carries_no_credential() {
        val label = DeepLinkImport.logLabel(cfg)
        assertFalse(label, label.contains("s3cret"))
        assertFalse(label, label.contains("alpha"))
    }
}
