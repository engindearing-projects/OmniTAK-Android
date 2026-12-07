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
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import soy.engindearing.omnitak.mobile.data.CSREnrollmentService
import soy.engindearing.omnitak.mobile.data.CertVault
import soy.engindearing.omnitak.mobile.data.ConnectionProtocol
import soy.engindearing.omnitak.mobile.data.ServerStoreApi
import soy.engindearing.omnitak.mobile.data.TAKServer
import soy.engindearing.omnitak.mobile.data.net.TakTls
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.cert.X509Certificate
import java.util.Date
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

    @Test
    fun `it says whether the server was added or the entry that was there was updated`() = runTest {
        val manager = makeManager(FakeServerStore(), this)
        advanceUntilIdle()

        assertEquals(EnrolledSave.ADDED, manager.enroll(enrolled("first-passphrase")))
        advanceUntilIdle()
        assertEquals(EnrolledSave.UPDATED, manager.enroll(enrolled("second-passphrase")))
        advanceUntilIdle()
        assertEquals("another port is another server", EnrolledSave.ADDED, manager.enroll(enrolled("third-passphrase"), port = 19))
    }

    @Test
    fun `enrolling again for a server that is already saved gives the entry the new certificate password`() = runTest {
        val store = FakeServerStore()
        val manager = makeManager(store, this)
        advanceUntilIdle()
        manager.enroll(enrolled("first-passphrase"))
        advanceUntilIdle()
        val firstId = manager.servers.value.single().id

        manager.enroll(enrolled("second-passphrase"))
        advanceUntilIdle()

        val list = manager.servers.value
        assertEquals("the new certificate password", "second-passphrase", list.single().certificatePassword)
        assertEquals("still one entry, not two", 1, list.size)
        assertEquals("it keeps its id", firstId, list.single().id)
        assertEquals("what the next start reads is the same list", list, store.saved)
    }

    @Test
    fun `after every enrollment the saved password opens the certificate file the vault holds`() = runTest {
        // The failure this guards: the enrollment overwrote the file with a new passphrase, the entry kept
        // the old one, and after a restart the file no longer opened ("PKCS12 key store mac invalid").
        val vault = MemoryVault()
        val (cert, keys) = newClientIdentity()
        fun enrollOnce(passphrase: String): CSREnrollmentService.Result {
            val bytes = CSREnrollmentService(vault).buildPkcs12(cert, emptyList(), keys, passphrase.toCharArray())
            vault.files["127.0.0.1-operator.p12"] = bytes
            return enrolled(passphrase)
        }
        val store = FakeServerStore()
        val manager = makeManager(store, this)
        advanceUntilIdle()

        manager.enroll(enrollOnce("first-passphrase"))
        advanceUntilIdle()
        assertTrue("first enrollment", opensWithSavedPassword(store.saved.single(), vault))

        manager.enroll(enrollOnce("second-passphrase"))
        advanceUntilIdle()
        assertTrue("second enrollment", opensWithSavedPassword(store.saved.single(), vault))

        manager.enroll(enrollOnce("third-passphrase"))
        advanceUntilIdle()
        assertTrue("third enrollment", opensWithSavedPassword(store.saved.single(), vault))
        assertEquals(1, store.saved.size)
    }

    @Test
    fun `a server enrolled again has its connection dropped and dialed again`() = runTest {
        val manager = makeManager(FakeServerStore(), this)
        advanceUntilIdle()
        manager.enroll(enrolled("first-passphrase"))
        advanceUntilIdle()
        val id = manager.servers.value.single().id
        assertNotNull("dialed once", manager.serverStates.value[id])

        manager.enroll(enrolled("second-passphrase"))

        // The old connection was built with the old passphrase and is gone at once: its state entry is
        // removed, and the new one reports its state only when its collector runs.
        assertNull("the old connection was dropped", manager.serverStates.value[id])
        advanceUntilIdle()
        assertNotNull("a new one was dialed", manager.serverStates.value[id])
    }

    @Test
    fun `enrolling again keeps the entry's place, default flag, Marti API port and stored login`() = runTest {
        val manager = makeManager(FakeServerStore(), this)
        advanceUntilIdle()
        manager.addServer(
            TAKServer(id = "other", name = "Other", host = "127.0.0.1", port = 19, protocol = ConnectionProtocol.TLS.wire, useTLS = true),
        )
        advanceUntilIdle()
        val earlier = manager.addServer(
            TAKServer(
                id = "enrolled-before",
                name = "Team server",
                host = "127.0.0.1",
                port = 9,
                protocol = ConnectionProtocol.TLS.wire,
                useTLS = true,
                certificateName = "127.0.0.1-operator.p12",
                certificatePassword = "first-passphrase",
                username = "operator",
                password = "login-secret",
                isDefault = true,
                secureApiPort = 9443,
            ),
        )
        advanceUntilIdle()
        manager.setActive(earlier.id)

        manager.enroll(enrolled("second-passphrase"))
        advanceUntilIdle()

        val list = manager.servers.value
        assertEquals("no second entry", listOf("other", "enrolled-before"), list.map { it.id })
        val entry = list.last()
        assertEquals("second-passphrase", entry.certificatePassword)
        assertTrue("the default flag stays", entry.isDefault)
        assertEquals("the Marti API port, which an enrollment does not know, stays", 9443, entry.secureApiPort)
        assertEquals("a stored login stays", "login-secret", entry.password)
        assertEquals("it is still the active server, with the new passphrase", entry, manager.activeServer.value)
    }

    @Test
    fun `a server that was switched off is on, dialed and the active server again once it is enrolled`() = runTest {
        val manager = makeManager(FakeServerStore(), this)
        advanceUntilIdle()
        manager.enroll(enrolled("first-passphrase"))
        advanceUntilIdle()
        val id = manager.servers.value.single().id
        manager.toggleEnabled(id)
        advanceUntilIdle()
        assertFalse(manager.servers.value.single().enabled)
        assertNull("switched off: not dialed", manager.serverStates.value[id])

        manager.enroll(enrolled("second-passphrase"))
        advanceUntilIdle()

        // The message after an enrollment says "Enrolled & connected", so the server has to be.
        val entry = manager.servers.value.single()
        assertEquals("second-passphrase", entry.certificatePassword)
        assertTrue(entry.enabled)
        assertNotNull(manager.serverStates.value[id])
        assertEquals(id, manager.activeServer.value?.id)
    }

    @Test
    fun `an enrollment for another port or host adds a second entry`() = runTest {
        val manager = makeManager(FakeServerStore(), this)
        advanceUntilIdle()
        manager.enroll(enrolled("first-passphrase"), port = 9)
        advanceUntilIdle()

        manager.enroll(enrolled("second-passphrase"), port = 19, name = "Other port")
        advanceUntilIdle()

        val list = manager.servers.value
        assertEquals(listOf(9, 19), list.map { it.port })
        assertEquals(listOf("first-passphrase", "second-passphrase"), list.map { it.certificatePassword })
        assertEquals(2, list.map { it.id }.toSet().size)
    }

    @Test
    fun `enrolling again as another user points the entry at the new user's certificate and CA pin`() = runTest {
        val manager = makeManager(FakeServerStore(), this)
        advanceUntilIdle()
        manager.enroll(enrolled("first-passphrase"))
        advanceUntilIdle()
        val id = manager.servers.value.single().id

        // The file is named from the host and the user name, so another user is another file.
        manager.enroll(
            enrolled("other-passphrase", certificateName = "127.0.0.1-medic.p12", caCertificateName = "ca-127.0.0.1-medic.pem"),
            username = "medic",
        )
        advanceUntilIdle()

        val entry = manager.servers.value.single()
        assertEquals(id, entry.id)
        assertEquals("medic", entry.username)
        assertEquals("127.0.0.1-medic.p12", entry.certificateName)
        assertEquals("other-passphrase", entry.certificatePassword)
        assertEquals("ca-127.0.0.1-medic.pem", entry.caCertificateName)
    }

    @Test
    fun `enrolling again when the server sent no CA keeps the CA pin the entry had`() = runTest {
        val manager = makeManager(FakeServerStore(), this)
        advanceUntilIdle()
        manager.enroll(enrolled("first-passphrase"))
        advanceUntilIdle()

        manager.enroll(enrolled("second-passphrase", caCertificateName = null))
        advanceUntilIdle()

        val entry = manager.servers.value.single()
        assertEquals("ca-127.0.0.1-operator.pem", entry.caCertificateName)
        assertEquals("second-passphrase", entry.certificatePassword)
    }

    // ------------------------------------------------------------------
    // Test infrastructure: an in-memory vault and real certificate material
    // ------------------------------------------------------------------

    /**
     * In-memory [CertVault] for pure-JVM tests. [CertVault.read] is open and the protected
     * File constructor is used, so no Android Context is touched; the directory is never read.
     */
    private class MemoryVault : CertVault(java.io.File(System.getProperty("java.io.tmpdir"), "omnitak-test-vault")) {
        val files = mutableMapOf<String, ByteArray>()

        override fun read(name: String): ByteArray? = files[name]
    }

    /** The check the TLS code makes at the start of a connection: open the file with the saved password. */
    private fun opensWithSavedPassword(entry: TAKServer, vault: CertVault): Boolean =
        TakTls.clientKeyManagers(entry.certificateName, entry.certificatePassword, vault) != null

    private fun newClientIdentity(): Pair<X509Certificate, KeyPair> {
        val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val now = Date()
        val dn = X500Name("CN=operator")
        val builder = JcaX509v3CertificateBuilder(
            dn, BigInteger.valueOf(System.nanoTime()), now, Date(now.time + 24L * 60 * 60 * 1000), dn, keys.public,
        )
        val signer = JcaContentSignerBuilder("SHA256WithRSA").build(keys.private)
        return JcaX509CertificateConverter().getCertificate(builder.build(signer)) to keys
    }
}
