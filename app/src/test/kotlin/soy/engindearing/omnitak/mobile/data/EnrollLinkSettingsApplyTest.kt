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
 * The `callsign` and `tiles` of an enrollment link, applied after a successful enrollment. Both
 * enrollment paths (a link opened from outside the app, and a QR scanned in the app's
 * own scanner) call [DeepLinkImport.applyLinkSettings], so one link gives one result.
 * These run the real preferences store against a file-backed DataStore.
 */
class EnrollLinkSettingsApplyTest {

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

    private fun config(callsign: String?, tileUrl: String? = null) = ImportedServerConfig(
        name = "Team Server",
        host = "tak.example.com",
        port = 8089,
        useTLS = true,
        username = "alpha",
        password = "token",
        callsign = callsign,
        tileUrl = tileUrl,
    )

    @Test fun a_link_with_a_callsign_sets_the_operator_callsign() = runBlocking {
        store.update { it.copy(callsign = "OMNI-1") }

        DeepLinkImport.applyLinkSettings(store, config("ALPHA-1"))

        assertEquals("ALPHA-1", store.prefs.first().callsign)
    }

    @Test fun a_link_without_a_callsign_keeps_the_operator_callsign() = runBlocking {
        store.update { it.copy(callsign = "ROCKFACE") }

        DeepLinkImport.applyLinkSettings(store, config(null))

        assertEquals("ROCKFACE", store.prefs.first().callsign)
    }

    @Test fun nothing_else_in_the_preferences_changes() = runBlocking {
        store.update { it.copy(callsign = "OMNI-1", team = "Red", selfUid = "ANDROID-keep") }

        DeepLinkImport.applyLinkSettings(store, config("ALPHA-1"))

        val prefs = store.prefs.first()
        assertEquals("Red", prefs.team)
        assertEquals("ANDROID-keep", prefs.selfUid)
    }

    @Test fun a_link_with_tiles_sets_the_custom_basemap() = runBlocking {
        store.update { it.copy(callsign = "OMNI-1", mapProvider = MapProvider.TOPO_HINT, customTileUrl = "") }

        DeepLinkImport.applyLinkSettings(store, config(null, "https://maps.example/range/{z}/{x}/{y}.png"))

        val prefs = store.prefs.first()
        assertEquals(MapProvider.WMTS_CUSTOM, prefs.mapProvider)
        assertEquals("https://maps.example/range/{z}/{x}/{y}.png", prefs.customTileUrl)
        assertEquals("OMNI-1", prefs.callsign)   // a link without a callsign keeps it
    }

    @Test fun a_link_without_tiles_keeps_the_basemap() = runBlocking {
        store.update { it.copy(mapProvider = MapProvider.OSM_RASTER, customTileUrl = "https://mine.example/{z}/{x}/{y}.png") }

        DeepLinkImport.applyLinkSettings(store, config("ALPHA-1"))

        val prefs = store.prefs.first()
        assertEquals(MapProvider.OSM_RASTER, prefs.mapProvider)
        assertEquals("https://mine.example/{z}/{x}/{y}.png", prefs.customTileUrl)
        assertEquals("ALPHA-1", prefs.callsign)
    }

    @Test fun the_message_names_the_callsign_only_when_the_link_set_one() {
        assertEquals("Enrolled & connected: Team Server as ALPHA-1", DeepLinkImport.enrolledMessage(config("ALPHA-1")))
        assertEquals("Enrolled & connected: Team Server", DeepLinkImport.enrolledMessage(config(null)))
    }
}
