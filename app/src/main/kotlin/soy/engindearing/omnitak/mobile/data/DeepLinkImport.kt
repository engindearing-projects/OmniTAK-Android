package soy.engindearing.omnitak.mobile.data

import android.net.Uri
import soy.engindearing.omnitak.mobile.ui.components.normalizeTileUrlPlaceholders

/**
 * GAP-105 rest — onboarding via deep link. Mirrors ATAK / OpenTAKserver's
 * QR-onboarding pattern: scan a QR (any phone camera handles it natively),
 * the resulting URL deep-links into the app, we parse it and apply the
 * server config in one tap.
 *
 * URL shapes we accept today:
 *
 * 1. `tak://com.atakmap.app/enroll?host=argustak.com%3A8089&username=u&token=t`
 *    — the STANDARD ATAK / TAK Server / ArgusTAK enrollment QR (#100). The
 *    `host` carries the (URL-encoded) connection `host:port`; `username` +
 *    `token` are one-time CSR-enrollment credentials. Parsed by
 *    [isEnrollLink] / [parseEnrollLink] and routed to the CSR enroll flow.
 *
 * 2. `atak://com.atakmap.app/connect?host=tak.example.com&port=8089&proto=tls`
 *    — matches the de-facto ATAK Quick-Connect format some onboarding
 *    portals already generate. We tolerate either `tls=true` or
 *    `proto=tls`. ATAK's own client also reads `username` / `token`.
 *
 * 3. `omnitak://server?host=...&port=...&tls=true&user=...&pw=...&name=...`
 *    — our own future-proof scheme so we don't have to depend on ATAK's
 *    URL conventions for new fields (callsign, team, basemap, etc.).
 *
 * The parser intentionally avoids cert / data-package zip handling for
 * now — that's filed as the next iteration of GAP-105 (full ATAK
 * data-package import with embedded P12 client certs).
 */
data class ImportedServerConfig(
    val name: String,
    val host: String,
    val port: Int,
    val useTLS: Boolean,
    val username: String?,
    val password: String?,
    // CSR enrollment port (TAK default 8446). Used only when username +
    // password are present and the server speaks TLS — see [needsEnrollment].
    val enrollmentPort: Int = 8446,
    // Trust-all during enrollment by default so a single QR works for both
    // self-signed and publicly-trusted (Let's Encrypt) endpoints. Override
    // with trust=ca / trustselfsigned=false on the link for strict validation.
    val trustSelfSigned: Boolean = true,
    // Optional callsign the issuing server assigns this operator. Applied to
    // the operator's own callsign after a successful enrollment, so a team
    // server can onboard a phone with nothing to type. Null = leave as is.
    val callsign: String? = null,
    // Optional basemap the issuing server offers (an XYZ tile template, https only). Applied as
    // the Custom basemap after a successful enrollment, so a team that serves its own map tiles
    // (offline imagery on its own network) gets them with nothing to type. Null = leave as is.
    val tileUrl: String? = null,
) {
    /**
     * A TLS server with username + password can't connect with bare creds —
     * TAK Servers gate the streaming port behind mutual TLS. When we have
     * both, the right move is to CSR-enroll a client cert first (same flow
     * as the Quick Connect screen) rather than add a cert-less server that
     * will be rejected at the handshake.
     */
    val needsEnrollment: Boolean
        get() = useTLS && !username.isNullOrBlank() && !password.isNullOrEmpty()
}

object DeepLinkImport {
    /**
     * Returns true when the URI carries a configuration-profile payload
     * (`omnitak://profile?d=…`). Check this BEFORE [isServerConfig] because
     * the `omnitak://` scheme is shared between both URL shapes.
     */
    fun isProfileConfig(uri: Uri?): Boolean = ProfileQrCodec.isProfileUri(uri)

    /**
     * Decode a profile URI produced by [ProfileQrCodec.encode].
     * Returns null if the URI is malformed or the JSON payload can't be
     * parsed — callers should surface a user-visible error in that case.
     */
    fun parseProfileConfig(uri: Uri): ConfigProfile? = ProfileQrCodec.decode(uri)

    /** Accept any URI we recognise as a server-onboarding payload.
     *  Restricted to `atak://` and `omnitak://` schemes only — HTTP/HTTPS
     *  links from arbitrary sources could be used for drive-by server injection. */
    fun isServerConfig(uri: Uri?): Boolean {
        if (uri == null) return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme !in setOf("atak", "omnitak")) return false
        return !uri.getQueryParameter("host").isNullOrBlank()
    }

    /**
     * #100 — recognise the *standard* ATAK / TAK Server / ArgusTAK
     * enrollment deep link:
     *
     *   `tak://com.atakmap.app/enroll?host=<host>[:port]&username=<u>&token=<t>`
     *
     * This is what ArgusTAK / ATAK / TAK Server emit in their onboarding QR
     * codes. It is shaped differently from our [isServerConfig] connect form:
     *  - the path is `/enroll` (the connect form has no path),
     *  - the `host` query param frequently carries `host:port` (URL-encoded,
     *    e.g. `argustak.com%3A8089`) rather than a separate `port=`,
     *  - the credential is a one-time CSR-enrollment `token`, not a password.
     *
     * Accepts the `tak`, `atak`, and `omnitak` schemes so the same QR works
     * whether the generator used ATAK's canonical `tak://` host
     * (`com.atakmap.app`) or just the scheme. HTTP/HTTPS are intentionally
     * excluded — same drive-by-injection guard as [isServerConfig].
     */
    fun isEnrollLink(uri: Uri?): Boolean {
        if (uri == null) return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme !in setOf("tak", "atak", "omnitak")) return false
        // The path is the discriminator: `…/enroll`. Uri.path can be null for
        // opaque URIs, so fall back to a substring probe on the raw string.
        val isEnrollPath = uri.path?.trimEnd('/')?.endsWith("enroll", ignoreCase = true) == true ||
            uri.toString().contains("/enroll", ignoreCase = true)
        if (!isEnrollPath) return false
        return !uri.getQueryParameter("host").isNullOrBlank()
    }

    /**
     * Parse a [isEnrollLink] enrollment URI into an [ImportedServerConfig]
     * ready for the CSR enrollment flow. Returns null when the link is
     * missing the host or enrollment credentials (the caller should toast a
     * friendly error rather than silently dropping the import).
     *
     * Field mapping:
     *  - `host` → split on `:` so `argustak.com:8089` yields host
     *    `argustak.com` + **connection** port 8089. A bare host with no
     *    colon defaults the connection port to 8089 (TAK streaming default).
     *  - `username` → CSR auth username (becomes the cert CN).
     *  - `token`  → CSR auth secret. Carried in [ImportedServerConfig.password]
     *    because [CSREnrollmentService] sends username+secret as HTTP Basic
     *    auth to `/Marti/api/tls/signClient/v2` — the token IS the password
     *    on the enrollment endpoint.
     *  - enrollment port → defaults to 8446 (TAK Server's cert-enrollment
     *    port, which differs from the 8089 connection port), overridable via
     *    `enrollport` / `enrollmentport` on the link for servers that colocate
     *    enrollment on a non-standard port.
     */
    fun parseEnrollLink(uri: Uri): ImportedServerConfig? {
        // `host` may be percent-encoded host:port (Uri.getQueryParameter
        // already decodes %3A → ':'). Split host from the connection port.
        val rawHost = uri.getQueryParameter("host")?.trim().orEmpty()
        if (rawHost.isBlank()) return null
        val (host, portFromHost) = splitHostPort(rawHost)
        if (host.isBlank()) return null

        val username = uri.getQueryParameter("username")?.takeIf { it.isNotBlank() }
            ?: return null
        // ATAK uses `token`; tolerate `password` as a fallback for generators
        // that reuse the connect-form param name on an enroll link.
        val token = (uri.getQueryParameter("token") ?: uri.getQueryParameter("password"))
            ?.takeIf { it.isNotEmpty() } ?: return null

        // Connection port: prefer host:port suffix, then an explicit ?port=,
        // else the TAK streaming default 8089.
        val connectPort = portFromHost
            ?: uri.getQueryParameter("port")?.toIntOrNull()?.takeIf { it in 1..65535 }
            ?: 8089

        // Enrollment port is a SEPARATE port from the connection port — TAK
        // Server enrolls on 8446 by default. Overridable for non-standard rigs.
        val enrollmentPort = (uri.getQueryParameter("enrollport")
            ?: uri.getQueryParameter("enrollmentport"))
            ?.toIntOrNull()?.takeIf { it in 1..65535 } ?: 8446

        // Trust-all during enrollment by default so a single QR onboards both
        // self-signed (self-hosted TAK Server) and publicly-trusted (ArgusTAK
        // behind Let's Encrypt) endpoints. Override with trust=ca on the link.
        val trustRaw = (uri.getQueryParameter("trustselfsigned")
            ?: uri.getQueryParameter("trust"))?.lowercase()
        val trustSelfSigned = trustRaw !in setOf("false", "ca", "system", "0", "no")

        val name = uri.getQueryParameter("name")?.takeIf { it.isNotBlank() } ?: host

        return ImportedServerConfig(
            name = name,
            host = host,
            port = connectPort,
            useTLS = true,            // enrollment is always mTLS
            username = username,
            password = token,         // token = the enrollment Basic-auth secret
            enrollmentPort = enrollmentPort,
            trustSelfSigned = trustSelfSigned,
            callsign = sanitizeCallsign(uri.getQueryParameter("callsign")),
            tileUrl = sanitizeTileUrl(uri.getQueryParameter("tiles")),
        )
    }

    /**
     * An optional `tiles=` from an enrollment link: the basemap's XYZ tile template
     * (`https://host/{z}/{x}/{y}.png`, the same form the Custom basemap field takes). Only an
     * https template with a host and `{z}`, `{x}` and `{y}` is taken (after the usual `${z}` /
     * `{$z}` variants are normalised); anything else is ignored and the basemap is left as it is.
     *
     * `internal` so it can be unit-tested without Robolectric.
     */
    internal fun sanitizeTileUrl(raw: String?): String? {
        val url = normalizeTileUrlPlaceholders(raw?.trim() ?: return null)
        if (url.isEmpty() || url.length > MAX_TILE_URL || url.any { it.isISOControl() || it.isWhitespace() }) return null
        if (!url.startsWith("https://", ignoreCase = true) || url.length <= "https://".length) return null
        if (listOf("{z}", "{x}", "{y}").any { it !in url }) return null
        // No host to ask (`https:///{z}/{x}/{y}`, a port that isn't one): not a single tile could load,
        // so taking it would only swap a working basemap for a blank one.
        if (tileHost(url) == null) return null
        return url
    }

    internal const val MAX_TILE_URL = 1024

    /**
     * An optional `callsign=` from an enrollment link, made safe to use as
     * the operator's callsign: trimmed, control characters dropped, at most
     * [MAX_CALLSIGN] characters. Null when absent or blank, so the operator's
     * current callsign is kept.
     *
     * `internal` so it can be unit-tested without Robolectric.
     */
    internal fun sanitizeCallsign(raw: String?): String? {
        val cleaned = raw?.filterNot { it.isISOControl() }?.trim() ?: return null
        return cleaned.take(MAX_CALLSIGN).trim().takeIf { it.isNotEmpty() }
    }

    internal const val MAX_CALLSIGN = 40

    /**
     * After a successful enrollment, take what the link named: the callsign, and the basemap
     * (`tiles`, set as the Custom basemap). Both enrollment paths call this (a link opened from
     * outside the app, and a QR scanned in the app), so the same link gives the same result
     * either way. What the link doesn't name is left as it is.
     */
    suspend fun applyLinkSettings(prefs: UserPrefsStore, cfg: ImportedServerConfig) {
        if (cfg.callsign == null && cfg.tileUrl == null) return
        prefs.update { current ->
            var next = current
            cfg.callsign?.let { next = next.copy(callsign = it) }
            cfg.tileUrl?.let { next = next.copy(mapProvider = MapProvider.WMTS_CUSTOM, customTileUrl = it) }
            next
        }
    }

    /**
     * What the operator is told once an enrollment has gone through. When the link also switched the
     * basemap (`tiles`), it says where the map now comes from: the host only, since the path of a tile
     * server often holds a key.
     */
    fun enrolledMessage(cfg: ImportedServerConfig): String {
        val enrolled = "Enrolled & connected: ${cfg.name}" + (cfg.callsign?.let { " as $it" } ?: "")
        val tiles = cfg.tileUrl ?: return enrolled
        return "$enrolled. Basemap " + (tileHost(tiles)?.let { "set to $it" } ?: "changed")
    }

    /**
     * The host a tile template points at, to tell the operator where the map comes from: lower case,
     * with no scheme, user-info, port, path or query. Null when there is no host to name.
     *
     * Read by hand rather than with [Uri] (which needs Robolectric to run in a unit test) or
     * [java.net.URI] (which refuses the `{z}/{x}/{y}` braces). The host ends at the first `/`, `\`,
     * `?` or `#` (the HTTP client and browsers read a backslash in an https address as a slash), and it
     * is what follows the last `@` before that, so `https://maps.example@evil.example/...` names
     * evil.example, the one that is actually asked. What is left after the host must be a port; an
     * address the HTTP client would refuse gives null rather than a host that may not be the one asked.
     *
     * `internal` so it can be unit-tested without Robolectric.
     */
    internal fun tileHost(url: String): String? {
        val trimmed = url.trim()
        val schemeEnd = trimmed.indexOf("://")
        val hasScheme = schemeEnd > 0 && trimmed.substring(0, schemeEnd).all { it.isLetterOrDigit() || it in "+-." }
        val afterScheme = if (hasScheme) trimmed.substring(schemeEnd + 3) else trimmed
        val authorityEnd = afterScheme.indexOfAny(charArrayOf('/', '\\', '?', '#'))
        val authority = (if (authorityEnd >= 0) afterScheme.substring(0, authorityEnd) else afterScheme)
            .substringAfterLast('@')

        val host: String
        val port: String
        if (authority.startsWith("[")) {
            // An IPv6 address keeps its brackets; the colons inside them are not a port.
            val close = authority.indexOf(']')
            if (close < 0) return null
            host = authority.substring(0, close + 1)
            port = authority.substring(close + 1)
        } else {
            val colon = authority.indexOf(':')
            host = if (colon >= 0) authority.substring(0, colon) else authority
            port = if (colon >= 0) authority.substring(colon) else ""
        }
        if (port.isNotEmpty() && (port[0] != ':' || !port.drop(1).all { it.isDigit() })) return null
        return host.takeIf { it.isNotEmpty() && it != "[]" }?.lowercase()
    }

    /**
     * How a server that came from a link is named in the log: its name and address only. The
     * link itself must never be logged, because it carries the enrollment token or a password,
     * and the device log ends up in bug reports.
     */
    fun logLabel(cfg: ImportedServerConfig): String = "'${cfg.name}' (${cfg.host}:${cfg.port})"

    /**
     * Split a `host` or `host:port` string into (host, port?). Tolerates a
     * trailing colon with no port and a non-numeric port (treated as no
     * port). Bracketed IPv6 literals (`[::1]:8089`) are handled so the
     * colons inside the address aren't mistaken for the port separator.
     *
     * `internal` so it can be unit-tested without Robolectric — this is the
     * load-bearing decode of the URL-encoded `host=argustak.com%3A8089` form.
     */
    internal fun splitHostPort(value: String): Pair<String, Int?> {
        val v = value.trim()
        if (v.startsWith("[")) {
            // IPv6: [addr]:port
            val close = v.indexOf(']')
            if (close < 0) return v to null
            val addr = v.substring(1, close)
            val rest = v.substring(close + 1)
            val port = rest.removePrefix(":").toIntOrNull()?.takeIf { it in 1..65535 }
            return addr to port
        }
        val idx = v.lastIndexOf(':')
        if (idx <= 0 || idx == v.length - 1) return v.removeSuffix(":") to null
        val maybePort = v.substring(idx + 1).toIntOrNull()?.takeIf { it in 1..65535 }
        // A malformed/out-of-range port after the colon must not poison the
        // hostname (DNS would fail on "host:abc") — strip to the host portion
        // and report no port so the caller falls back to its default.
        return v.substring(0, idx) to maybePort
    }

    /**
     * Parse a server-config URI. Returns null if the URI doesn't carry
     * a usable host or port — the caller should toast a friendly error
     * rather than silently dropping the import.
     */
    fun parseServerConfig(uri: Uri): ImportedServerConfig? {
        val host = uri.getQueryParameter("host")?.trim().orEmpty()
        if (host.isBlank()) return null

        val port = uri.getQueryParameter("port")?.toIntOrNull() ?: 8089
        if (port !in 1..65535) return null

        val tlsFromFlag = uri.getQueryParameter("tls")?.equals("true", ignoreCase = true)
        val tlsFromProto = uri.getQueryParameter("proto")?.equals("tls", ignoreCase = true)
        val useTLS = tlsFromFlag ?: tlsFromProto ?: (port == 8089)

        // Both schemes share the credential param names, with shorthand
        // `user` / `pw` in our own scheme to keep QR payloads tighter.
        val username = (uri.getQueryParameter("username")
            ?: uri.getQueryParameter("user"))
            ?.takeIf { it.isNotBlank() }
        val password = (uri.getQueryParameter("password")
            ?: uri.getQueryParameter("pw"))
            ?.takeIf { it.isNotEmpty() }

        val name = uri.getQueryParameter("name")?.takeIf { it.isNotBlank() }
            ?: host

        val enrollmentPort = (uri.getQueryParameter("enrollmentport")
            ?: uri.getQueryParameter("enrollport"))
            ?.toIntOrNull()?.takeIf { it in 1..65535 } ?: 8446

        val trustRaw = (uri.getQueryParameter("trustselfsigned")
            ?: uri.getQueryParameter("trust"))?.lowercase()
        val trustSelfSigned = trustRaw !in setOf("false", "ca", "system", "0", "no")

        return ImportedServerConfig(
            name = name,
            host = host,
            port = port,
            useTLS = useTLS,
            username = username,
            password = password,
            enrollmentPort = enrollmentPort,
            trustSelfSigned = trustSelfSigned,
        )
    }

    /** Convert an [ImportedServerConfig] to a [TAKServer] ready for the manager. */
    fun toServer(cfg: ImportedServerConfig): TAKServer = TAKServer(
        name = cfg.name,
        host = cfg.host,
        port = cfg.port,
        protocol = if (cfg.useTLS) ConnectionProtocol.TLS.wire else ConnectionProtocol.TCP.wire,
        useTLS = cfg.useTLS,
        username = cfg.username,
        password = cfg.password,
    )
}
