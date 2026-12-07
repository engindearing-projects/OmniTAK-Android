package soy.engindearing.omnitak.mobile.domain

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import soy.engindearing.omnitak.mobile.data.CSREnrollmentService
import soy.engindearing.omnitak.mobile.data.ConnectionProtocol
import soy.engindearing.omnitak.mobile.data.ServerStoreApi
import soy.engindearing.omnitak.mobile.data.TAKServer
import kotlin.coroutines.ContinuationInterceptor

/**
 * The three ways to enroll (a link opened from outside the app, a QR scanned in the app, the
 * Enroll screen) save the server through [ServerManager.addEnrolledServer]. Every enrollment
 * makes a new client certificate with a new random passphrase and writes it over the file of
 * the same name, so a server that is enrolled again must take the new passphrase with it.
 *
 * Each test lets the first save settle (advanceUntilIdle) before the next step, the way a
 * person does: the first save into an empty store is read back by hydrate().
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ServerManagerEnrollmentSaveTest {

    private class FakeServerStore : ServerStoreApi {
        private val _servers = MutableStateFlow<List<TAKServer>>(emptyList())
        private val _activeId = MutableStateFlow<String?>(null)

        override val servers: Flow<List<TAKServer>> = _servers.asStateFlow()
        override val activeServerId: Flow<String?> = _activeId.asStateFlow()

        val saved: List<TAKServer> get() = _servers.value

        override suspend fun saveServers(list: List<TAKServer>) {
            _servers.value = list
        }

        override suspend fun saveActiveServerId(id: String?) {
            _activeId.value = id
        }
    }

    private fun makeManager(store: ServerStoreApi, scope: TestScope): ServerManager {
        val dispatcher = scope.coroutineContext[ContinuationInterceptor]!!
        return ServerManager(
            store = store,
            externalScope = CoroutineScope(dispatcher + SupervisorJob()),
        )
    }

    // What CSREnrollmentService.enroll() hands back: the file is named from the host and the
    // user name, the passphrase is new every time.
    private fun enrolled(
        passphrase: String,
        certificateName: String = "127.0.0.1-operator.p12",
        caCertificateName: String? = "ca-127.0.0.1-operator.pem",
    ) = CSREnrollmentService.Result(
        certificateName = certificateName,
        certificatePassword = passphrase,
        caCertificateName = caCertificateName,
    )

    // A closed port on this machine: a dial fails at once, and nothing leaves the host.
    private fun ServerManager.enroll(
        enrolled: CSREnrollmentService.Result,
        name: String = "Team server",
        port: Int = 9,
        username: String? = "operator",
        enrollmentPort: Int = 8446,
    ) = addEnrolledServer(
        name = name,
        host = "127.0.0.1",
        port = port,
        username = username,
        enrollmentPort = enrollmentPort,
        enrolled = enrolled,
    )

    @Test
    fun `a first enrollment adds the server with its certificate, passphrase and CA pin`() = runTest {
        val store = FakeServerStore()
        val manager = makeManager(store, this)
        advanceUntilIdle()

        manager.enroll(enrolled("first-passphrase"), enrollmentPort = 9446)
        advanceUntilIdle()

        val saved = manager.servers.value.single()
        assertEquals("Team server", saved.name)
        assertEquals("127.0.0.1", saved.host)
        assertEquals(9, saved.port)
        assertEquals(ConnectionProtocol.TLS.wire, saved.protocol)
        assertTrue(saved.useTLS)
        assertEquals("operator", saved.username)
        assertNull("the login the enrollment used is not kept", saved.password)
        assertEquals("127.0.0.1-operator.p12", saved.certificateName)
        assertEquals("first-passphrase", saved.certificatePassword)
        assertEquals("ca-127.0.0.1-operator.pem", saved.caCertificateName)
        assertEquals(9446, saved.enrollmentPort)
        assertTrue(saved.enabled)
        assertFalse(saved.allowUntrustedTls)
        assertEquals("what is saved is the list", manager.servers.value, store.saved)
        assertEquals("the first enabled server is where messages go by default", saved.id, manager.activeServer.value?.id)
        assertNotNull("an enabled server is dialed", manager.serverStates.value[saved.id])
    }
}
