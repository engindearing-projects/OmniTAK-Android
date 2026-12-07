package soy.engindearing.omnitak.mobile.data

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * A shareable configuration snapshot that a captain/staff generates and
 * teammates import by scanning a QR code.
 *
 * SECURITY CONTRACT:
 * - No private certs, cert passphrases, or server passwords ever live here.
 * - [servers] strips all secrets via [ProfileServer.fromServer] before inclusion.
 * - [enrollmentPointer] carries only connection parameters; the joining teammate
 *   enrolls their own cert through the normal CSR flow.
 * - Callsign is intentionally omitted — each teammate keeps their own.
 *
 * QR payload: `omnitak://profile?d=<base64url(gzip(json))>`
 * Target < 2 KB so a standard QR (version ≤ 14) scans reliably at a glance.
 */
@Serializable
data class ConfigProfile(
    /** Stable UUID — survives rename. */
    val id: String = UUID.randomUUID().toString(),
    /** Human-readable label shown in the profile list and QR import preview. */
    val name: String,

    // ── Identity template ───────────────────────────────────────────────────
    /** Default team color for teammates who import this profile. */
    val team: String = "Cyan",
    // Callsign is deliberately excluded — each operator sets their own.

    // ── Servers (secrets stripped) ──────────────────────────────────────────
    val servers: List<ProfileServer> = emptyList(),

    // ── Enrollment pointer ──────────────────────────────────────────────────
    /**
     * Where a new teammate should enroll their client cert. Only present when
     * the server requires mTLS (useTLS + username in [servers]). Points at the
     * CSR enrollment HTTPS port (TAK default 8446).
     */
    val enrollmentPointer: EnrollmentPointer? = null,

    // ── Map ─────────────────────────────────────────────────────────────────
    val mapProvider: String = MapProvider.TOPO_HINT.name,
    val customTileUrl: String = "",

    // ── Units & coordinates ─────────────────────────────────────────────────
    val coordFormat: String = CoordFormat.LATLON_DECIMAL.name,
    val distanceUnit: String = DistanceUnit.METRIC.name,

    // ── Feature toggles ─────────────────────────────────────────────────────
    val callsignCardVisible: Boolean = true,
    val gridEnabled: Boolean = false,
    val drawingsVisible: Boolean = true,
    val aircraftVisible: Boolean = true,
    val contactsVisible: Boolean = true,
    val useMilStdSelfSymbol: Boolean = true,

    // ── Mesh settings ────────────────────────────────────────────────────────
    val autoPublishMeshToTak: Boolean = true,
    val broadcastOverMesh: Boolean = true,
    val meshBroadcastIntervalSecs: Int = 30,
    val meshNodesLayerVisible: Boolean = true,
)

/**
 * A server entry safe for QR export: host/port/protocol only, no secrets.
 *
 * Cert names are intentionally included (non-secret) so teammates know which
 * cert file they need to enroll; the actual P12 bytes and passphrase stay in
 * the device CertVault.
 *
 * Username is intentionally excluded — it is PII (often the callsign) and
 * the teammate enters their own credentials during the CSR enrollment flow.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class ProfileServer(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val protocol: String,
    val useTLS: Boolean,
    val allowUntrustedTls: Boolean = false,
    /**
     * The server's Marti REST API port when it is not the conventional 8443 (#199, iOS #114
     * parity); null = 8443. Written only when set, whatever the encoder's defaults setting,
     * so the payload of a profile whose servers have no such port is the one it always was.
     * A profile made before this field existed has no such key and reads as null.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val secureApiPort: Int? = null,
    // username / password / certificatePassword / certificateName intentionally excluded.
) {
    companion object {
        /** Strip secrets and PII from a [TAKServer] before adding to a profile. */
        fun fromServer(s: TAKServer): ProfileServer = ProfileServer(
            id = s.id,
            name = s.name,
            host = s.host,
            port = s.port,
            protocol = s.protocol,
            useTLS = s.useTLS,
            allowUntrustedTls = s.allowUntrustedTls,
            secureApiPort = s.secureApiPort,
            // username intentionally excluded — PII; teammate enters at enrollment.
        )

        /** Reconstitute a [TAKServer] from an imported profile server entry.
         *  Secrets stay null — the operator enrolls their own cert afterward.
         *  [allowUntrustedTls] is intentionally NOT propagated from the profile:
         *  an imported QR must not silently disable TLS trust on the recipient's
         *  device. The teammate can override it manually after import if needed. */
        fun toServer(ps: ProfileServer): TAKServer = TAKServer(
            id = ps.id,
            name = ps.name,
            host = ps.host,
            port = ps.port,
            protocol = ps.protocol,
            useTLS = ps.useTLS,
            allowUntrustedTls = false,
            // A port that is not one (a hand-made payload) is left out rather than carried: it would
            // be dialed as written. The Marti API port is not a secret, so it travels with the server.
            secureApiPort = ps.secureApiPort?.takeIf { it in 1..65535 },
            // username intentionally null — not in profile (PII); teammate provides at enrollment.
        )
    }
}

/**
 * Where a teammate should hit the CSR enrollment endpoint.
 *
 * Username is intentionally excluded from this pointer — it is PII
 * (often the callsign) and each teammate enters their own credentials
 * during the enrollment flow. Only connection parameters are shared.
 */
@Serializable
data class EnrollmentPointer(
    val host: String,
    val enrollmentPort: Int = 8446,
    /** Full enrollment URL if different from the standard TAK pattern. */
    val enrollUrl: String? = null,
    // username intentionally excluded — PII; teammate enters at enrollment.
    val trustSelfSigned: Boolean = true,
)
