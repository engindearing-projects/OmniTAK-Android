package soy.engindearing.omnitak.mobile.domain

import android.content.Context
import android.util.Log
import android.util.Xml
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.xmlpull.v1.XmlPullParser
import soy.engindearing.omnitak.mobile.data.CertVault
import soy.engindearing.omnitak.mobile.data.ConnectionProtocol
import soy.engindearing.omnitak.mobile.data.TAKServer
import java.io.ByteArrayInputStream
import java.io.File
import java.io.StringReader
import java.util.zip.ZipInputStream

/**
 * Auto-import any TAK data-package `.zip` dropped into the app's external
 * import dir (`<app>/files/import/`). Used as a sideloading path on real
 * devices where the SAF file picker is flaky for sub-MB cert files.
 *
 * Push a zip with `adb push <name>.zip /sdcard/Android/data/<app-id>/files/import/`
 * and the next app launch will:
 *   1. Read server.pref and any .p12s out of the zip, in memory
 *   2. Parse server.pref for connectString + cert name/password
 *   3. Save .p12s into [CertVault]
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
        var serverPrefXml: String? = null
        // Certificates are held here until server.pref has been checked, so a package that is
        // turned away leaves nothing in the vault.
        val certificates = mutableListOf<Pair<String, ByteArray>>()
        ZipInputStream(zip.inputStream()).use { zin ->
            while (true) {
                val entry = zin.nextEntry ?: break
                if (entry.isDirectory) {
                    zin.closeEntry()
                    continue
                }
                val bytes = zin.readBytes()
                zin.closeEntry()
                val name = entry.name
                when {
                    name.endsWith("server.pref", ignoreCase = true) -> {
                        serverPrefXml = String(bytes, Charsets.UTF_8)
                    }
                    name.endsWith(".p12", ignoreCase = true) -> {
                        certificates += name.substringAfterLast('/') to bytes
                    }
                }
            }
        }

        val xml = serverPrefXml ?: error("server.pref missing in ${zip.name}")
        val parsed = parseServerPref(xml)
        val connect = parsed.connectString ?: error("connectString missing in ${zip.name}")
        val (host, port, protoTag) = parseConnectString(connect)
        val useTLS = protoTag.equals("ssl", ignoreCase = true) || protoTag.equals("tls", ignoreCase = true)
        val certFileName = parsed.certificateLocation?.substringAfterLast('/')

        certificates.forEach { (displayName, bytes) -> certVault.importBytes(displayName, bytes) }

        val server = TAKServer(
            name = parsed.description ?: zip.nameWithoutExtension,
            host = host,
            port = port,
            protocol = if (useTLS) ConnectionProtocol.TLS.wire else ConnectionProtocol.TCP.wire,
            useTLS = useTLS,
            certificateName = certFileName,
            certificatePassword = parsed.clientPassword,
        )
        serverManager.addServer(server)
        Log.i(TAG, "Added server: ${server.name} → ${server.host}:${server.port} TLS=${server.useTLS} cert=${server.certificateName}")
    }

    private data class ParsedPref(
        val description: String?,
        val connectString: String?,
        val certificateLocation: String?,
        val clientPassword: String?,
        val caLocation: String?,
        val caPassword: String?,
    )

    private fun parseServerPref(xml: String): ParsedPref {
        val parser: XmlPullParser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(StringReader(xml))
        var description: String? = null
        var connect: String? = null
        var certLoc: String? = null
        var clientPw: String? = null
        var caLoc: String? = null
        var caPw: String? = null
        var event = parser.eventType
        var currentKey: String? = null
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "entry") {
                currentKey = parser.getAttributeValue(null, "key")
            } else if (event == XmlPullParser.TEXT && currentKey != null) {
                val text = parser.text?.trim().orEmpty()
                if (text.isNotEmpty()) {
                    when (currentKey) {
                        "description0" -> description = text
                        "connectString0" -> connect = text
                        "certificateLocation" -> certLoc = text
                        "clientPassword" -> clientPw = text
                        "caLocation" -> caLoc = text
                        "caPassword" -> caPw = text
                    }
                }
            } else if (event == XmlPullParser.END_TAG && parser.name == "entry") {
                currentKey = null
            }
            event = parser.next()
        }
        return ParsedPref(description, connect, certLoc, clientPw, caLoc, caPw)
    }

    /** "host:port:proto" → triple. */
    private fun parseConnectString(s: String): Triple<String, Int, String> {
        val parts = s.split(":")
        require(parts.size >= 2) { "connectString must be host:port[:proto]: $s" }
        val host = parts[0]
        val port = parts[1].toInt()
        val proto = parts.getOrNull(2) ?: "tcp"
        return Triple(host, port, proto)
    }

    companion object {
        private const val TAG = "DataPackageBootstrap"
        private const val IMPORT_DIR = "import"
    }
}
