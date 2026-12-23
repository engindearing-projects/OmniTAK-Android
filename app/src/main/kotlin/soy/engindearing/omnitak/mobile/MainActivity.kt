package soy.engindearing.omnitak.mobile

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.lifecycleScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import soy.engindearing.omnitak.mobile.data.CSREnrollmentService
import soy.engindearing.omnitak.mobile.data.DeepLinkImport
import soy.engindearing.omnitak.mobile.data.ImportedServerConfig
import soy.engindearing.omnitak.mobile.data.ScreenRotation
import soy.engindearing.omnitak.mobile.domain.EnrolledSave
import soy.engindearing.omnitak.mobile.ui.navigation.AppNav
import soy.engindearing.omnitak.mobile.ui.onboarding.OnboardingFlow
import soy.engindearing.omnitak.mobile.ui.onboarding.OnboardingManager
import soy.engindearing.omnitak.mobile.ui.theme.AppSystemBars
import soy.engindearing.omnitak.mobile.ui.theme.OmniTAKTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        holdScreenRotation()
        enableEdgeToEdge(
            statusBarStyle = AppSystemBars.style,
            navigationBarStyle = AppSystemBars.style,
        )
        setContent {
            OmniTAKTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    val context = LocalContext.current
                    var onboardingDone by remember {
                        mutableStateOf(OnboardingManager.isComplete(context))
                    }
                    if (!onboardingDone) {
                        OnboardingFlow(onComplete = {
                            OnboardingManager.markComplete(context)
                            onboardingDone = true
                        })
                    } else {
                        AppNav()
                    }
                }
            }
        }

        handleImportIntent(intent, restored = savedInstanceState != null)
        handleChatNotificationIntent(intent)

        // Re-open the TLS socket on every foreground resume if Android
        // killed the read loop while we were backgrounded (Doze, app
        // standby, network swap). Cold-launch reconnect lives in
        // ServerManager.hydrate; this hook handles foreground-resume.
        // Issue #6.
        //
        // Issue #75 — also force an immediate location refresh on resume
        // (fused cache + active single-shot) instead of waiting for the
        // next passive interval tick, so the self-marker snaps back to a
        // live position right after screen-on. Foreground-only; no
        // background-location permission involved.
        val app = applicationContext as OmniTAKApp
        lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    app.serverManager.reconnectIfNeeded()
                    app.locationProvider.requestImmediateFix()
                }
            },
        )
    }

    override fun onResume() {
        super.onResume()
        (application as? OmniTAKApp)?.refreshConnectionService()
    }

    /**
     * #214 - hold the screen in the operator's chosen orientation.
     *
     * The saved mode is read here, before `setContent`, so the app opens in it and does not
     * start in the phone's orientation and then turn. It is read from the store rather than
     * from [OmniTAKApp.latestPrefs], which is still all defaults until the first read has
     * finished. The read is the same one the Application started, so it waits only for what
     * is left of it. If it fails the mode is Auto, which is what the app did before.
     *
     * After that the stored mode is followed, so the Settings row and the bottom bar shortcut
     * both just write the preference. Setting the same orientation again does nothing.
     */
    private fun holdScreenRotation() {
        val app = applicationContext as OmniTAKApp
        val saved = runCatching {
            runBlocking { app.userPrefsStore.prefs.first().screenRotation }
        }.getOrDefault(ScreenRotation.DEFAULT)
        requestedOrientation = saved.orientation
        lifecycleScope.launch {
            app.userPrefsStore.prefs
                .map { it.screenRotation }
                .distinctUntilChanged()
                .collect { requestedOrientation = it.orientation }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleImportIntent(intent)
        handleChatNotificationIntent(intent)
    }

    /**
     * #173 follow-up — a mesh-chat notification tap carries
     * [MeshChatNotifier.EXTRA_CONVERSATION_ID]. Publish it to
     * [OmniTAKApp.pendingChatConversation] so AppNav opens that thread.
     */
    private fun handleChatNotificationIntent(intent: Intent?) {
        val convoId = intent?.getStringExtra(
            soy.engindearing.omnitak.mobile.domain.MeshChatNotifier.EXTRA_CONVERSATION_ID,
        ) ?: return
        if (convoId.isBlank()) return
        (applicationContext as OmniTAKApp).pendingChatConversation.value = convoId
    }

    /**
     * GAP-105 rest / #100 — handle `tak://` / `atak://` / `omnitak://` deep
     * links carrying a server-onboarding payload (enrollment QR, connect link,
     * or config profile). Singletask launchMode means a second scan while the
     * app is open re-enters via [onNewIntent] instead of spawning a new task.
     */
    /** The data package an intent hands over: a .zip opened (VIEW) or shared (SEND) as content. */
    private fun dataPackageUri(intent: Intent?): android.net.Uri? {
        intent ?: return null
        val type = (intent.type ?: intent.data?.takeIf { it.scheme == "content" }?.let { contentResolver.getType(it) })
            ?.lowercase()
        val zip = type == "application/zip" || type == "application/x-zip-compressed"
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data?.takeIf { zip && it.scheme == "content" }
            Intent.ACTION_SEND -> if (zip) streamExtra(intent)?.takeIf { it.scheme == "content" } else null
            else -> null
        }
    }

    @Suppress("DEPRECATION")
    private fun streamExtra(intent: Intent): android.net.Uri? =
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }

    private fun handleImportIntent(intent: Intent?, restored: Boolean = false) {
        // A data package (.zip) opened from Files or another app, or shared to OmniTAK. Not again
        // when the activity is only being recreated with the intent it was started with.
        dataPackageUri(intent)?.let { uri ->
            // Nor when it is reopened from Recents, which hands over the same intent again.
            if (restored || (intent?.flags ?: 0) and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
            (applicationContext as OmniTAKApp).dataPackages.offerUri(uri)
            return
        }
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return

        // Profile import takes priority — check BEFORE server-config because
        // both share the `omnitak://` scheme (profile = omnitak://profile?d=…).
        // Route through the same ImportPreviewDialog used by the in-app scanner
        // so the user can review and confirm before the profile is applied.
        if (DeepLinkImport.isProfileConfig(uri)) {
            val profile = DeepLinkImport.parseProfileConfig(uri)
            if (profile == null) {
                Toast.makeText(this, "Invalid profile QR code", Toast.LENGTH_LONG).show()
                return
            }
            val app = applicationContext as OmniTAKApp
            // Publish to the pending-import flow; AppNav observes it and
            // shows ImportPreviewDialog — same flow as the in-app QR scanner.
            app.pendingProfileImport.value = profile
            Log.i("OmniTAK", "Queued deep-link profile import '${profile.name}' for user review")
            return
        }

        // #100 — the standard ATAK / TAK Server / ArgusTAK enrollment QR
        // (`tak://…/enroll?host=&username=&token=`). Check BEFORE isServerConfig:
        // an `atak://…/enroll` link also satisfies the connect-form matcher, and
        // we want it to CSR-enroll (token = enrollment secret) rather than be
        // added cert-less and rejected at the mTLS handshake.
        if (DeepLinkImport.isEnrollLink(uri)) {
            val enrollCfg = DeepLinkImport.parseEnrollLink(uri)
            if (enrollCfg == null) {
                Toast.makeText(
                    this,
                    "Enrollment link missing host, username, or token",
                    Toast.LENGTH_LONG,
                ).show()
                return
            }
            enrollFromDeepLink(enrollCfg)
            return
        }

        if (!DeepLinkImport.isServerConfig(uri)) return

        val cfg = DeepLinkImport.parseServerConfig(uri)
        if (cfg == null) {
            Toast.makeText(
                this,
                "Onboarding link missing host or port",
                Toast.LENGTH_LONG,
            ).show()
            return
        }

        // username + password on a TLS server → CSR auto-enroll (easy connect).
        // Otherwise fall back to the cert-less add (plain TCP / anon SSL).
        if (cfg.needsEnrollment) {
            enrollFromDeepLink(cfg)
        } else {
            val app = applicationContext as OmniTAKApp
            val server = DeepLinkImport.toServer(cfg)
            app.serverManager.addServer(server)
            // The link itself is never logged: it can carry a password.
            Log.i("OmniTAK", "Imported server ${DeepLinkImport.logLabel(cfg)} from a link")
            Toast.makeText(
                this,
                "Added server: ${server.name} (${server.host}:${server.port})",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    /**
     * Easy-connect auto-enroll: scan a QR / open a deep link carrying
     * host + username + password, request a client cert from the TAK
     * Server's `/Marti/api/tls/signClient/v2` endpoint, then add the
     * server with the enrolled `.p12` wired up. Mirrors EnrollServerScreen.
     */
    private fun enrollFromDeepLink(cfg: ImportedServerConfig) {
        val app = applicationContext as OmniTAKApp
        Toast.makeText(this, "Enrolling with ${cfg.host}…", Toast.LENGTH_SHORT).show()

        lifecycleScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    CSREnrollmentService(app.certVault).enroll(
                        CSREnrollmentService.Config(
                            host = cfg.host,
                            enrollmentPort = cfg.enrollmentPort,
                            username = cfg.username!!,
                            password = cfg.password!!,
                            trustSelfSigned = cfg.trustSelfSigned,
                        ),
                    )
                }
            }
            result.onSuccess { enrolled ->
                // The issuing server named this operator (and maybe the team's basemap):
                // take them, so the operator shows correctly on the team's map with
                // nothing to type.
                DeepLinkImport.applyLinkSettings(app.userPrefsStore, cfg)
                val saved = app.serverManager.addEnrolledServer(
                    name = cfg.name,
                    host = cfg.host,
                    port = cfg.port,
                    username = cfg.username,
                    enrollmentPort = cfg.enrollmentPort,
                    enrolled = enrolled,
                )
                // The link itself is never logged: it carries the enrollment token.
                val what = if (saved == EnrolledSave.UPDATED) "Enrolled again + updated" else "Enrolled + added"
                Log.i("OmniTAK", "$what server ${DeepLinkImport.logLabel(cfg)} from a link")
                Toast.makeText(
                    this@MainActivity,
                    DeepLinkImport.enrolledMessage(cfg),
                    Toast.LENGTH_LONG,
                ).show()
            }
            result.onFailure { e ->
                Log.e("OmniTAK", "Deep-link enrollment failed for ${cfg.host}", e)
                Toast.makeText(
                    this@MainActivity,
                    "Enrollment failed: ${e.message ?: e.javaClass.simpleName}",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }
}
