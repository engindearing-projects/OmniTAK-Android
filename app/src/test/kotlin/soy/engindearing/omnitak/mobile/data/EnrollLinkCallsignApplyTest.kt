package soy.engindearing.omnitak.mobile.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The `callsign` of an enrollment link, applied after a successful enrollment. Both
 * enrollment paths (a link opened from outside the app, and a QR scanned in the app's
 * own scanner) call [DeepLinkImport.applyLinkCallsign], so one link gives one callsign.
 * These run the real preferences store against a file-backed DataStore.
 */
class EnrollLinkCallsignApplyTest {

    @get:Rule val tmp = TemporaryFolder()

    private lateinit var dsScope: CoroutineScope
    private lateinit var store: UserPrefsStore

    @Before fun setUp() {
        dsScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        store = UserPrefsStore(
            PreferenceDataStoreFactory.create(
                scope = dsScope,
                produceFile = { File(tmp.root, "user_prefs.preferences_pb") },
            ),
        )
    }

    @After fun tearDown() {
        dsScope.cancel()
    }

    private fun config(callsign: String?) = ImportedServerConfig(
        name = "Team Server",
        host = "tak.example.com",
        port = 8089,
        useTLS = true,
        username = "alpha",
        password = "token",
        callsign = callsign,
    )

    @Test fun a_link_with_a_callsign_sets_the_operator_callsign() = runBlocking {
        store.update { it.copy(callsign = "OMNI-1") }

        DeepLinkImport.applyLinkCallsign(store, config("ALPHA-1"))

        assertEquals("ALPHA-1", store.prefs.first().callsign)
    }

    @Test fun a_link_without_a_callsign_keeps_the_operator_callsign() = runBlocking {
        store.update { it.copy(callsign = "ROCKFACE") }

        DeepLinkImport.applyLinkCallsign(store, config(null))

        assertEquals("ROCKFACE", store.prefs.first().callsign)
    }

    @Test fun nothing_else_in_the_preferences_changes() = runBlocking {
        store.update { it.copy(callsign = "OMNI-1", team = "Red", selfUid = "ANDROID-keep") }

        DeepLinkImport.applyLinkCallsign(store, config("ALPHA-1"))

        val prefs = store.prefs.first()
        assertEquals("Red", prefs.team)
        assertEquals("ANDROID-keep", prefs.selfUid)
    }

    @Test fun the_message_names_the_callsign_only_when_the_link_set_one() {
        assertEquals("Enrolled & connected: Team Server as ALPHA-1", DeepLinkImport.enrolledMessage(config("ALPHA-1")))
        assertEquals("Enrolled & connected: Team Server", DeepLinkImport.enrolledMessage(config(null)))
    }
}
