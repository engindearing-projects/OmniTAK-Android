package soy.engindearing.omnitak.mobile.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * #199 - the optional "Marti API port" of the Add Server form. Empty means the default and is stored
 * as no port; a port is 1 to 65535; anything else is refused by the form (it must never reach the REST
 * client, which would dial it as written).
 */
class MartiApiPortInputTest {

    private fun parse(text: String) = MartiApiPortInput.parse(text)

    @Test fun an_empty_field_is_the_default() {
        assertEquals(MartiApiPortInput.Default, parse(""))
    }

    @Test fun spaces_only_is_still_the_default() {
        assertEquals(MartiApiPortInput.Default, parse("   "))
    }

    @Test fun a_port_is_read_as_one() {
        assertEquals(MartiApiPortInput.Port(9443), parse("9443"))
        assertEquals(MartiApiPortInput.Port(8443), parse("8443"))
    }

    @Test fun the_two_ends_of_the_range_are_ports() {
        assertEquals(MartiApiPortInput.Port(1), parse("1"))
        assertEquals(MartiApiPortInput.Port(65535), parse("65535"))
    }

    @Test fun zero_and_one_past_the_top_are_not() {
        assertEquals(MartiApiPortInput.Invalid, parse("0"))
        assertEquals(MartiApiPortInput.Invalid, parse("65536"))
    }

    @Test fun five_digits_that_are_too_big_are_not() {
        // The form holds at most five digits, so this is the largest thing it can be asked to read.
        assertEquals(MartiApiPortInput.Invalid, parse("99999"))
    }

    @Test fun a_number_too_big_for_an_int_does_not_throw() {
        assertEquals(MartiApiPortInput.Invalid, parse("99999999999999999999"))
    }

    @Test fun something_that_is_not_a_number_is_not_a_port() {
        assertEquals(MartiApiPortInput.Invalid, parse("abc"))
        assertEquals(MartiApiPortInput.Invalid, parse("84 43"))
        assertEquals(MartiApiPortInput.Invalid, parse("-1"))
        assertEquals(MartiApiPortInput.Invalid, parse("8443.5"))
    }

    @Test fun leading_zeros_are_the_same_port() {
        assertEquals(MartiApiPortInput.Port(8443), parse("08443"))
    }

    @Test fun spaces_around_a_port_are_ignored() {
        assertEquals(MartiApiPortInput.Port(9443), parse(" 9443 "))
    }

    // ---------------------------------------------------- the server it ends up in

    @Test fun a_server_saved_before_the_port_existed_loads_with_none() {
        // The server list as an older build wrote it: no secureApiPort key at all.
        val old = """{"id":"a","name":"HQ","host":"tak.example.com","port":8089,"protocol":"tls","useTLS":true}"""
        val loaded = Json { ignoreUnknownKeys = true }.decodeFromString(TAKServer.serializer(), old)
        assertNull(loaded.secureApiPort)
    }

    @Test fun a_server_saved_with_a_port_loads_with_it() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val saved = TAKServer(id = "a", name = "HQ", host = "h", port = 8089, secureApiPort = 9443)
        val loaded = json.decodeFromString(TAKServer.serializer(), json.encodeToString(TAKServer.serializer(), saved))
        assertEquals(9443, loaded.secureApiPort)
    }
}
