package soy.engindearing.omnitak.mobile.domain

import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.BasicConstraints
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import soy.engindearing.omnitak.mobile.data.CaTrust
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.util.Date

/** A TAK connection package's server settings, as the Servers tab and the import folder read them. */
class ConnectionPackageTest {

    private fun serverPref(caLocation: String? = "cert/truststore-HQ.p12", connect: String = "tak.example:8089:ssl") = """
        <?xml version='1.0' standalone='yes'?>
        <preferences>
          <preference version="1" name="cot_streams">
            <entry key="count" class="class java.lang.Integer">1</entry>
            <entry key="description0" class="class java.lang.String">HQ</entry>
            <entry key="enabled0" class="class java.lang.Boolean">true</entry>
            <entry key="connectString0" class="class java.lang.String">$connect</entry>
          </preference>
          <preference version="1" name="com.atakmap.app_preferences">
            <entry key="displayServerConnectionWidget" class="class java.lang.Boolean">true</entry>
            ${caLocation?.let { "<entry key=\"caLocation\" class=\"class java.lang.String\">$it</entry>" } ?: ""}
            <entry key="caPassword" class="class java.lang.String">atakatak</entry>
            <entry key="clientPassword" class="class java.lang.String">atakatak</entry>
            <entry key="certificateLocation" class="class java.lang.String">cert/omni.p12</entry>
          </preference>
        </preferences>
    """.trimIndent().toByteArray()

    private val ca: X509Certificate = selfSignedCa("CN=HQ Root CA")

    private fun truststore(cert: X509Certificate, password: String = "atakatak"): ByteArray {
        val ks = KeyStore.getInstance("PKCS12")
        ks.load(null, null)
        ks.setCertificateEntry("ca", cert)
        return ByteArrayOutputStream().also { ks.store(it, password.toCharArray()) }.toByteArray()
    }

    @Test fun reads_atak_s_server_pref() {
        val pref = ConnectionPackage.parsePref(serverPref().toString(Charsets.UTF_8))
        assertEquals("HQ", pref.description)
        assertEquals("tak.example:8089:ssl", pref.connectString)
        assertEquals("cert/omni.p12", pref.certificateLocation)
        assertEquals("atakatak", pref.clientPassword)
        assertEquals("cert/truststore-HQ.p12", pref.caLocation)
        assertEquals(Triple("tak.example", 8089, "ssl"), ConnectionPackage.parseConnectString("tak.example:8089:ssl"))
        assertEquals(Triple("tak.example", 8087, "tcp"), ConnectionPackage.parseConnectString("tak.example:8087"))
    }

    @Test fun the_server_and_its_private_ca_are_set_up() {
        val plan = ConnectionPackage.plan(
            mapOf(
                "cert/server.pref" to serverPref(),
                "cert/truststore-HQ.p12" to truststore(ca),
                "cert/omni.p12" to byteArrayOf(1, 2, 3),
            ),
            fallbackName = "pkg",
            publicAnchors = emptyList(),
        )!!
        assertEquals("HQ", plan.server.name)
        assertEquals("tak.example", plan.server.host)
        assertEquals(8089, plan.server.port)
        assertTrue(plan.server.useTLS)
        assertEquals("omni.p12", plan.server.certificateName)
        assertEquals("atakatak", plan.server.certificatePassword)
        assertEquals(listOf("truststore-HQ.p12", "omni.p12"), plan.certificates.map { it.first })
        val (name, pem) = plan.caPem!!
        assertEquals(name, plan.server.caCertificateName)
        assertEquals(listOf(CaTrust.sha256Fingerprint(ca)), CaTrust.decodePemChain(pem).map { CaTrust.sha256Fingerprint(it) })
        assertNull(plan.caNote)
    }

    @Test fun a_ca_the_phone_trusts_publicly_is_never_pinned() {
        val plan = ConnectionPackage.plan(
            mapOf("server.pref" to serverPref(caLocation = "truststore-HQ.p12"), "truststore-HQ.p12" to truststore(ca)),
            "pkg",
            publicAnchors = listOf(ca),
        )!!
        assertNull(plan.caPem)
        assertNull(plan.server.caCertificateName)
        assertTrue(plan.caNote!!, plan.caNote!!.contains("HQ Root CA"))
    }

    @Test fun a_ca_that_can_t_be_checked_or_found_is_not_pinned() {
        val unchecked = ConnectionPackage.plan(
            mapOf("server.pref" to serverPref(caLocation = "truststore-HQ.p12"), "truststore-HQ.p12" to truststore(ca)),
            "pkg",
            publicAnchors = null,
        )!!
        assertNull(unchecked.caPem)
        assertNotNull(unchecked.caNote)
        val missing = ConnectionPackage.plan(mapOf("server.pref" to serverPref()), "pkg", emptyList())!!
        assertNull(missing.caPem)
        assertTrue(missing.caNote!!, missing.caNote!!.contains("truststore-HQ.p12"))
        val wrongPassword = ConnectionPackage.plan(
            mapOf("server.pref" to serverPref(caLocation = "t.p12"), "t.p12" to truststore(ca, password = "other")),
            "pkg",
            emptyList(),
        )!!
        assertNull(wrongPassword.caPem)
        assertNotNull(wrongPassword.caNote)
    }

    @Test fun a_plain_tcp_server_has_no_ca() {
        val plan = ConnectionPackage.plan(mapOf("server.pref" to serverPref(connect = "10.0.0.5:8087:tcp")), "pkg", emptyList())!!
        assertFalse(plan.server.useTLS)
        assertNull(plan.caNote)
        assertNull(plan.caPem)
    }

    @Test fun which_pref_file_is_read() {
        val other = "<preferences><preference name=\"x\"><entry key=\"locationCallsign\">A</entry></preference></preferences>".toByteArray()
        assertNull("no pref, no server", ConnectionPackage.plan(mapOf("a.p12" to ByteArray(1)), "pkg", emptyList()))
        val plan = ConnectionPackage.plan(mapOf("a/other.pref" to other, "b/server.pref" to serverPref(caLocation = null)), "pkg", emptyList())
        assertEquals("tak.example", plan!!.server.host)
        val named = ConnectionPackage.plan(
            mapOf("other.pref" to other, "connection.pref" to serverPref(caLocation = null)),
            "pkg",
            emptyList(),
        )
        assertEquals("tak.example", named!!.server.host)
        try {
            ConnectionPackage.plan(mapOf("other.pref" to other), "pkg", emptyList())
            error("a pref that names no server was taken")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("connectString"))
        }
    }

    private fun selfSignedCa(dn: String): X509Certificate {
        val kp = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val name = X500Name(dn)
        val now = System.currentTimeMillis()
        val builder = JcaX509v3CertificateBuilder(
            name,
            BigInteger.valueOf(now),
            Date(now - 60_000),
            Date(now + 365L * 86_400_000),
            name,
            kp.public,
        ).addExtension(Extension.basicConstraints, true, BasicConstraints(true))
        val signer = JcaContentSignerBuilder("SHA256withRSA").build(kp.private)
        return JcaX509CertificateConverter().getCertificate(builder.build(signer))
    }

    private fun installPlan() = ConnectionPackage.Plan(
        server = soy.engindearing.omnitak.mobile.data.TAKServer(name = "HQ", host = "tak.example", port = 8089, certificateName = "user.p12"),
        certificates = listOf("user.p12" to ByteArray(1)),
        caPem = null,
        caNote = null,
    )

    @org.junit.Test fun a_package_s_certificate_is_stored_under_its_own_name() {
        val stored = mutableListOf<String>()
        val done = ConnectionPackage.install(installPlan(), { null }, { n, _ -> stored.add(n); n }, { it }, unique = { "abc" })
        org.junit.Assert.assertEquals(listOf("abc-user.p12"), stored)
        org.junit.Assert.assertEquals("abc-user.p12", done.server.certificateName)
    }

    @org.junit.Test fun a_server_already_there_gets_no_files_written() {
        val stored = mutableListOf<String>()
        val there = installPlan().server.copy(name = "Mine")
        val done = ConnectionPackage.install(installPlan(), { there }, { n, _ -> stored.add(n); n }, { it })
        org.junit.Assert.assertTrue(stored.isEmpty())
        org.junit.Assert.assertFalse(done.added)
    }
}
