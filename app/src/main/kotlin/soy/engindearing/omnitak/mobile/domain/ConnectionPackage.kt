package soy.engindearing.omnitak.mobile.domain

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import soy.engindearing.omnitak.mobile.data.CaTrust
import soy.engindearing.omnitak.mobile.data.ConnectionProtocol
import soy.engindearing.omnitak.mobile.data.ManualPinResult
import soy.engindearing.omnitak.mobile.data.TAKServer
import java.io.ByteArrayInputStream
import java.io.StringReader
import java.security.KeyStore
import java.security.cert.X509Certificate

/**
 * The server settings in a TAK connection package: a `server.pref` naming the server
 * (`connectString0`, `description0`), the client certificate (`certificateLocation`,
 * `clientPassword`) and the server's CA (`caLocation`, `caPassword`), next to the `.p12` files
 * those name. Shared by the import folder ([DataPackageBootstrap]) and the Servers tab's
 * Import data package, so a package is read the same way by both.
 */
object ConnectionPackage {

    data class Pref(
        val description: String?,
        val connectString: String?,
        val certificateLocation: String?,
        val clientPassword: String?,
        val caLocation: String?,
        val caPassword: String?,
    )

    /**
     * What a package sets up: the [server] to add, the [certificates] to store first (every `.p12`
     * in the package, as before) and, when the package's CA truststore could be read and is safe to
     * pin, the [caPem] to store as the server's CA (its name and the PEM chain).
     */
    class Plan(
        val server: TAKServer,
        val certificates: List<Pair<String, ByteArray>>,
        val caPem: Pair<String, ByteArray>?,
        /** Why the package's CA was not pinned, when it names one; null when pinned or not named. */
        val caNote: String?,
    )

    /** The server a package's settings ended up as; [added] is false when it was already there. */
    data class Installed(val server: TAKServer, val added: Boolean)

    /**
     * Store [plan]'s certificates and add its server. A server already there for the same endpoint is
     * left as it is, and nothing is written. Each client certificate is stored under a name of its
     * own, so one package's `user.p12` never replaces another server's. The CA's name already follows
     * its contents.
     */
    fun install(
        plan: Plan,
        existing: (TAKServer) -> TAKServer?,
        store: (name: String, bytes: ByteArray) -> String?,
        add: (TAKServer) -> TAKServer,
        unique: () -> String = { java.util.UUID.randomUUID().toString().take(8) },
    ): Installed {
        existing(plan.server)?.let { return Installed(it, added = false) }
        val prefix = unique()
        val stored = plan.certificates.associate { (name, bytes) ->
            // The end of a long name is kept, and its ".p12" with it.
            name.lowercase() to store("$prefix-${name.takeLast(48)}", bytes)
        }
        plan.caPem?.let { (name, pem) -> store(name, pem) }
        val wanted = plan.server.certificateName
        val server = plan.server.copy(certificateName = wanted?.let { stored[it.lowercase()] ?: it })
        return Installed(add(server), added = true)
    }

    /** Whether a file in a package may hold server settings: ATAK's preference files end in .pref. */
    fun isPref(name: String): Boolean = name.endsWith(".pref", ignoreCase = true)

    fun isCertificate(name: String): Boolean = name.endsWith(".p12", ignoreCase = true)

    /**
     * The settings from [files] (a package's files, by their names in the zip), or null when no
     * `.pref` file is there. A file named server.pref is read first, then any other `.pref` that
     * names a server. Throws [IllegalStateException] or [IllegalArgumentException] when none names
     * a server or the one that does names a malformed one. [publicAnchors] are the CAs the phone
     * already trusts publicly ([CaTrust.builtInCas]): a CA among them is never pinned.
     */
    fun plan(
        files: Map<String, ByteArray>,
        fallbackName: String,
        publicAnchors: List<X509Certificate>?,
    ): Plan? {
        val prefs = files.entries.filter { isPref(it.key) }
            .sortedByDescending { it.key.endsWith("server.pref", ignoreCase = true) }
            .map { parsePref(it.value.toString(Charsets.UTF_8)) }
        if (prefs.isEmpty()) return null
        val parsed = prefs.firstOrNull { it.connectString != null } ?: prefs.first()
        val connect = parsed.connectString ?: error("connectString missing in server.pref")
        val (host, port, protoTag) = parseConnectString(connect)
        val useTLS = protoTag.equals("ssl", ignoreCase = true) || protoTag.equals("tls", ignoreCase = true)
        val certificates = files.filterKeys { isCertificate(it) }.map { (name, bytes) -> name.substringAfterLast('/') to bytes }

        var caPem: Pair<String, ByteArray>? = null
        var caNote: String? = null
        val caFile = parsed.caLocation?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        if (useTLS && caFile != null) {
            val bytes = files.entries.firstOrNull { it.key.substringAfterLast('/').equals(caFile, ignoreCase = true) }?.value
            if (bytes == null) {
                caNote = "the package doesn't hold its CA file $caFile"
            } else {
                val certs = truststoreCertificates(bytes, parsed.caPassword)
                when (val result = CaTrust.evaluateManualPin(CaTrust.encodePemChain(certs), publicAnchors)) {
                    is ManualPinResult.Ok -> caPem = result.fileName to CaTrust.encodePemChain(result.cas)
                    is ManualPinResult.PublicCa -> caNote = "its CA (${result.commonName}) is one the phone already trusts"
                    ManualPinResult.NoCa -> caNote = "no CA certificate could be read from $caFile"
                    ManualPinResult.CannotCheck -> caNote = "the phone's own CAs couldn't be read to check it against"
                    ManualPinResult.TooLarge -> caNote = "$caFile is too big to be a CA certificate"
                }
            }
        }

        val server = TAKServer(
            name = parsed.description ?: fallbackName,
            host = host,
            port = port,
            protocol = if (useTLS) ConnectionProtocol.TLS.wire else ConnectionProtocol.TCP.wire,
            useTLS = useTLS,
            certificateName = parsed.certificateLocation?.substringAfterLast('/'),
            certificatePassword = parsed.clientPassword,
            caCertificateName = caPem?.first,
        )
        return Plan(server, certificates, caPem, caNote)
    }

    fun parsePref(xml: String): Pref {
        val parser: XmlPullParser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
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
        return Pref(description, connect, certLoc, clientPw, caLoc, caPw)
    }

    /** "host:port:proto" → triple. */
    fun parseConnectString(s: String): Triple<String, Int, String> {
        val parts = s.split(":")
        require(parts.size >= 2) { "connectString must be host:port[:proto]: $s" }
        val host = parts[0]
        val port = parts[1].toInt()
        val proto = parts.getOrNull(2) ?: "tcp"
        return Triple(host, port, proto)
    }

    /**
     * Every certificate in a PKCS#12 truststore: its trusted-certificate entries, and the chains of
     * any key entries. Empty when the file can't be opened with [password].
     */
    fun truststoreCertificates(bytes: ByteArray, password: String?): List<X509Certificate> = runCatching {
        val ks = KeyStore.getInstance("PKCS12")
        ks.load(ByteArrayInputStream(bytes), password?.toCharArray() ?: CharArray(0))
        ks.aliases().toList().flatMap { alias ->
            val chain = ks.getCertificateChain(alias)?.toList().orEmpty()
            (chain + listOfNotNull(ks.getCertificate(alias))).filterIsInstance<X509Certificate>()
        }.distinctBy { CaTrust.sha256Fingerprint(it) }
    }.getOrDefault(emptyList())
}
