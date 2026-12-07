package soy.engindearing.omnitak.mobile.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * What the operator is told once an enrollment link has switched the basemap (its `tiles` parameter): where
 * the map now comes from, as the tile host and nothing more, because the path of a tile server often holds a key.
 * Plain JUnit: the host is read from the template by hand, without android.net.Uri, and with the `{z}/{x}/{y}`
 * braces left in.
 */
class EnrollBasemapMessageTest {

    private fun config(callsign: String?, tileUrl: String?) = ImportedServerConfig(
        name = "Team Server",
        host = "tak.example.com",
        port = 8089,
        useTLS = true,
        username = "alpha",
        password = "token",
        callsign = callsign,
        tileUrl = tileUrl,
    )

    // ── the message ───────────────────────────────────────────────────────

    @Test fun a_link_with_tiles_and_a_callsign_names_both() {
        assertEquals(
            "Enrolled & connected: Team Server as ALPHA-1. Basemap set to maps.example",
            DeepLinkImport.enrolledMessage(config("ALPHA-1", "https://maps.example/range/{z}/{x}/{y}.png")),
        )
    }

    @Test fun a_link_with_tiles_and_no_callsign_names_the_basemap_only() {
        assertEquals(
            "Enrolled & connected: Team Server. Basemap set to maps.example",
            DeepLinkImport.enrolledMessage(config(null, "https://maps.example/range/{z}/{x}/{y}.png")),
        )
    }

    @Test fun a_link_without_tiles_gets_the_message_it_always_did() {
        assertEquals("Enrolled & connected: Team Server as ALPHA-1", DeepLinkImport.enrolledMessage(config("ALPHA-1", null)))
        assertEquals("Enrolled & connected: Team Server", DeepLinkImport.enrolledMessage(config(null, null)))
    }

    @Test fun the_message_never_carries_the_path_the_key_the_port_or_the_login_of_the_template() {
        val message = DeepLinkImport.enrolledMessage(
            config("ALPHA-1", "https://tiles-user:tiles-pass@maps.example:8443/KEY-123/{z}/{x}/{y}.png?token=abc#top"),
        )

        assertEquals("Enrolled & connected: Team Server as ALPHA-1. Basemap set to maps.example", message)
        listOf("KEY-123", "token", "abc", "tiles-user", "tiles-pass", "8443", "https").forEach {
            assertFalse("the message should not show '$it': $message", it in message)
        }
    }

    @Test fun a_template_with_no_readable_host_still_says_the_basemap_changed() {
        // Such a template is let through by the link check (https, {z}, {x} and {y}) and does replace the basemap.
        assertEquals(
            "Enrolled & connected: Team Server. Basemap changed",
            DeepLinkImport.enrolledMessage(config(null, "https:///{z}/{x}/{y}.png")),
        )
    }

    // ── the host ──────────────────────────────────────────────────────────

    @Test fun host_of_a_plain_template() {
        assertEquals("maps.example", DeepLinkImport.tileHost("https://maps.example/{z}/{x}/{y}.png"))
        assertEquals("tiles.maps.example", DeepLinkImport.tileHost("https://tiles.maps.example/a/b/{z}/{x}/{y}.jpg"))
        assertEquals("10.0.0.5", DeepLinkImport.tileHost("https://10.0.0.5/{z}/{x}/{y}.png"))
    }

    @Test fun host_drops_the_port() {
        assertEquals("maps.example", DeepLinkImport.tileHost("https://maps.example:8443/{z}/{x}/{y}.png"))
        assertEquals("maps.example", DeepLinkImport.tileHost("https://maps.example:/{z}/{x}/{y}.png"))
    }

    @Test fun host_drops_the_user_info() {
        assertEquals("maps.example", DeepLinkImport.tileHost("https://user:secret@maps.example/{z}/{x}/{y}.png"))
        assertEquals("maps.example", DeepLinkImport.tileHost("https://user@maps.example:8443/{z}/{x}/{y}.png"))
    }

    @Test fun host_is_the_one_after_the_last_at_sign_so_a_login_cannot_pose_as_the_host() {
        assertEquals("evil.example", DeepLinkImport.tileHost("https://maps.example@evil.example/{z}/{x}/{y}.png"))
        assertEquals("evil.example", DeepLinkImport.tileHost("https://trusted.example:443@evil.example/{z}/{x}/{y}.png"))
        assertEquals("evil.example", DeepLinkImport.tileHost("https://a@b@evil.example/{z}/{x}/{y}.png"))
    }

    @Test fun host_is_lower_case_whatever_the_case_of_the_scheme_and_the_host() {
        assertEquals("maps.example", DeepLinkImport.tileHost("HTTPS://MAPS.EXAMPLE/{z}/{x}/{y}.png"))
        assertEquals("maps.example", DeepLinkImport.tileHost("Https://Maps.Example/{z}/{x}/{y}.png"))
    }

    @Test fun host_stops_where_the_path_the_query_or_the_fragment_starts() {
        assertEquals("maps.example", DeepLinkImport.tileHost("https://maps.example"))
        assertEquals("maps.example", DeepLinkImport.tileHost("https://maps.example/KEY-123/{z}/{x}/{y}.png"))
        assertEquals("maps.example", DeepLinkImport.tileHost("https://maps.example?key=KEY-123&t={z}/{x}/{y}"))
        assertEquals("maps.example", DeepLinkImport.tileHost("https://maps.example#{z}/{x}/{y}"))
        assertEquals("maps.example", DeepLinkImport.tileHost("https://maps.example:8443?{z}/{x}/{y}"))
    }

    @Test fun host_stops_at_a_backslash_as_it_does_at_a_slash() {
        // Browsers and the HTTP client the map uses read "\" as "/" in an https address.
        assertEquals("evil.example", DeepLinkImport.tileHost("https://evil.example\\@maps.example/{z}/{x}/{y}.png"))
        assertEquals("maps.example", DeepLinkImport.tileHost("https://maps.example\\{z}/{x}/{y}.png"))
    }

    @Test fun host_survives_the_braces_of_the_template() {
        assertEquals("maps.example", DeepLinkImport.tileHost("https://maps.example/{z}/{x}/{y}.png"))
        assertEquals("maps.example", DeepLinkImport.tileHost("https://maps.example/{z}/{x}/{y}"))
        // A subdomain placeholder is part of the host as written.
        assertEquals("{s}.tile.example", DeepLinkImport.tileHost("https://{s}.tile.example/{z}/{x}/{y}.png"))
    }

    @Test fun host_of_an_ipv6_address_keeps_its_brackets_and_drops_the_port() {
        assertEquals("[2001:db8::1]", DeepLinkImport.tileHost("https://[2001:DB8::1]:8443/{z}/{x}/{y}.png"))
        assertEquals("[::1]", DeepLinkImport.tileHost("https://[::1]/{z}/{x}/{y}.png"))
    }

    @Test fun host_of_an_address_without_a_scheme_is_still_read() {
        assertEquals("maps.example", DeepLinkImport.tileHost("maps.example/{z}/{x}/{y}.png"))
        assertEquals("maps.example", DeepLinkImport.tileHost("  https://maps.example/{z}/{x}/{y}.png  "))
    }

    @Test fun no_host_gives_null() {
        assertNull(DeepLinkImport.tileHost(""))
        assertNull(DeepLinkImport.tileHost("https://"))
        assertNull(DeepLinkImport.tileHost("https:///{z}/{x}/{y}.png"))
        assertNull(DeepLinkImport.tileHost("https://:8443/{z}/{x}/{y}.png"))
        assertNull(DeepLinkImport.tileHost("https://user@/{z}/{x}/{y}.png"))
        assertNull(DeepLinkImport.tileHost("https://[/{z}/{x}/{y}.png"))
    }

    @Test fun an_address_the_http_client_would_refuse_gives_null_rather_than_a_host_that_may_not_be_the_one() {
        // Not a port: the client refuses these, so naming a host from them could mislead.
        assertNull(DeepLinkImport.tileHost("https://maps.example:443.evil.example/{z}/{x}/{y}.png"))
        assertNull(DeepLinkImport.tileHost("https://2001:db8::1/{z}/{x}/{y}.png"))
        assertNull(DeepLinkImport.tileHost("https://[::1]x/{z}/{x}/{y}.png"))
    }
}
