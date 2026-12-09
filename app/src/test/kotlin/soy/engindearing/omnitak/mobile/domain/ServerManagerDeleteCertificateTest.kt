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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import soy.engindearing.omnitak.mobile.data.CertVault
import soy.engindearing.omnitak.mobile.data.ConnectionProtocol
import soy.engindearing.omnitak.mobile.data.ServerStoreApi
import soy.engindearing.omnitak.mobile.data.TAKServer
import java.io.File
import kotlin.coroutines.ContinuationInterceptor

/**
 * Deleting a server deletes the certificate files that were stored for it. The delete
 * confirmation says the server goes "and its enrollment", and the passwords already went;
 * the client certificate and the CA pin used to stay in the certificate store for good.
 * A file another server still uses stays.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ServerManagerDeleteCertificateTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private class FakeServerStore : ServerStoreApi {
        private val _servers = MutableStateFlow<List<TAKServer>>(emptyList())
        private val _activeId = MutableStateFlow<String?>(null)
        override val servers: Flow<List<TAKServer>> = _servers.asStateFlow()
        override val activeServerId: Flow<String?> = _activeId.asStateFlow()
        override suspend fun saveServers(list: List<TAKServer>) { _servers.value = list }
        override suspend fun saveActiveServerId(id: String?) { _activeId.value = id }
        fun seed(list: List<TAKServer>) { _servers.value = list }
    }

    /** The real vault over a folder of the test's own. */
    private class FolderVault(dir: File) : CertVault(dir)

    private lateinit var vaultDir: File

    private fun vaultWith(vararg names: String): CertVault {
        vaultDir = tmp.newFolder("tak-certs")
        names.forEach { File(vaultDir, it).writeText("contents of $it") }
        return FolderVault(vaultDir)
    }

    private fun stored(): List<String> = vaultDir.list()!!.sorted()

    private fun server(id: String, certificate: String? = null, ca: String? = null) = TAKServer(
        id = id,
        name = "Server $id",
        host = "$id.example",
        port = 8089,
        protocol = ConnectionProtocol.TLS.wire,
        useTLS = true,
        // Switched off: these tests are about files, and nothing should dial.
        enabled = false,
        certificateName = certificate,
        caCertificateName = ca,
    )

    private fun manager(store: ServerStoreApi, vault: CertVault, scope: TestScope): ServerManager {
        val dispatcher = scope.coroutineContext[ContinuationInterceptor]!!
        return ServerManager(
            store = store,
            certVault = vault,
            externalScope = CoroutineScope(dispatcher + SupervisorJob()),
        )
    }

    @Test
    fun `deleting a server deletes its client certificate and its CA pin`() = runTest {
        val vault = vaultWith("alpha-user.p12", "ca-alpha-user.pem")
        val store = FakeServerStore().apply { seed(listOf(server("alpha", "alpha-user.p12", "ca-alpha-user.pem"))) }
        val manager = manager(store, vault, this)
        advanceUntilIdle()

        manager.deleteServer("alpha")
        advanceUntilIdle()

        assertEquals("the deleted server's certificate files are still stored", emptyList<String>(), stored())
    }

    @Test
    fun `a certificate another server still uses is kept`() = runTest {
        val vault = vaultWith("shared.p12", "ca-shared.pem", "alpha-only.pem")
        val store = FakeServerStore().apply {
            seed(
                listOf(
                    server("alpha", "shared.p12", "alpha-only.pem"),
                    server("bravo", "shared.p12", "ca-shared.pem"),
                ),
            )
        }
        val manager = manager(store, vault, this)
        advanceUntilIdle()

        manager.deleteServer("alpha")
        advanceUntilIdle()

        assertEquals(listOf("ca-shared.pem", "shared.p12"), stored())
        assertTrue(manager.servers.value.any { it.id == "bravo" })
        assertFalse(manager.servers.value.any { it.id == "alpha" })
    }

    @Test
    fun `the files of other servers are not touched`() = runTest {
        val vault = vaultWith("alpha.p12", "bravo.p12", "ca-bravo.pem", "unrelated.p12")
        val store = FakeServerStore().apply {
            seed(listOf(server("alpha", "alpha.p12"), server("bravo", "bravo.p12", "ca-bravo.pem")))
        }
        val manager = manager(store, vault, this)
        advanceUntilIdle()

        manager.deleteServer("alpha")
        advanceUntilIdle()

        assertEquals(listOf("bravo.p12", "ca-bravo.pem", "unrelated.p12"), stored())
    }

    @Test
    fun `deleting a server with no certificate deletes nothing`() = runTest {
        val vault = vaultWith("bravo.p12")
        val store = FakeServerStore().apply { seed(listOf(server("alpha"), server("bravo", "bravo.p12"))) }
        val manager = manager(store, vault, this)
        advanceUntilIdle()

        manager.deleteServer("alpha")
        advanceUntilIdle()

        assertEquals(listOf("bravo.p12"), stored())
    }
}
