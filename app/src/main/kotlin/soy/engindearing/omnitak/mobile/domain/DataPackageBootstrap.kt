package soy.engindearing.omnitak.mobile.domain

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import soy.engindearing.omnitak.mobile.data.CaTrust
import soy.engindearing.omnitak.mobile.data.CertVault
import java.io.File
import java.util.zip.ZipInputStream

/**
 * Auto-import any TAK data-package `.zip` dropped into the app's external
 * import dir (`<app>/files/import/`). Used as a sideloading path on real
 * devices where the SAF file picker is flaky for sub-MB cert files.
 *
 * Push a zip with `adb push <name>.zip /sdcard/Android/data/<app-id>/files/import/`
 * and the next app launch will:
 *   1. Read server.pref and any .p12s out of the zip, in memory
 *   2. Parse server.pref for connectString + cert name/password ([ConnectionPackage])
 *   3. Save .p12s into [CertVault], and the server's CA from the truststore server.pref
 *      names (caLocation), pinned for that server unless the phone already trusts it publicly
 *   4. Add the server via [ServerManager.addServer] (auto-connects)
 *   5. Delete the zip, whether or not the import worked (see [ImportFolder])
 *
 * The app needs no storage permission for this folder, but the folder is not
 * private: it is on external storage and a USB connection can read it. That
 * is why the zip, which holds the certificate and its password, does not stay.
 */
class DataPackageBootstrap(
    private val context: Context,
    private val certVault: CertVault,
    private val serverManager: ServerManager,
) {

    private val scope = CoroutineScope(Dispatchers.IO)

    fun runIfNeeded() {
        scope.launch {
            val dir = context.getExternalFilesDir(IMPORT_DIR) ?: return@launch
            if (!dir.exists()) return@launch
            ImportFolder.drain(dir, import = ::importZip) { zip, failure ->
                if (failure == null) {
                    Log.i(TAG, "Imported ${zip.name} and removed it from the import folder")
                } else {
                    Log.w(TAG, "Import of ${zip.name} failed and it was removed: ${describe(failure)}")
                }
            }
        }
    }

    /**
     * What to log about a failed import. The reasons this class gives itself name a missing
     * file or a malformed connect string. Anything else may quote the text it choked on, and
     * server.pref holds a password, so only its kind is logged.
     */
    private fun describe(failure: Throwable): String =
        if (failure is IllegalStateException || failure is IllegalArgumentException) {
            "${failure.javaClass.simpleName}: ${failure.message}"
        } else {
            failure.javaClass.simpleName
        }

    private fun importZip(zip: File) {
        // Certificates are held here until server.pref has been checked, so a package that is
        // turned away leaves nothing in the vault.
        val files = mutableMapOf<String, ByteArray>()
        ZipInputStream(zip.inputStream()).use { zin ->
            while (true) {
                val entry = zin.nextEntry ?: break
                if (entry.isDirectory) {
                    zin.closeEntry()
                    continue
                }
                val name = entry.name
                if (ConnectionPackage.isPref(name) || ConnectionPackage.isCertificate(name)) {
                    files[name] = zin.readBytes()
                }
                zin.closeEntry()
            }
        }

        val plan = ConnectionPackage.plan(files, zip.nameWithoutExtension, CaTrust.builtInCas())
            ?: error("server.pref missing in ${zip.name}")
        val installed = ConnectionPackage.install(plan, serverManager::serverAt, certVault::importBytes, serverManager::addServer)
        if (!installed.added) {
            Log.i(TAG, "${installed.server.name} is already set up; it and its certificates were left as they are")
            return
        }
        plan.caNote?.let { Log.i(TAG, "The package's CA was not pinned: $it") }
        val server = installed.server
        Log.i(TAG, "Added server: ${server.name} → ${server.host}:${server.port} TLS=${server.useTLS} cert=${server.certificateName} ca=${server.caCertificateName}")
    }

    companion object {
        private const val TAG = "DataPackageBootstrap"
        private const val IMPORT_DIR = "import"
    }
}
