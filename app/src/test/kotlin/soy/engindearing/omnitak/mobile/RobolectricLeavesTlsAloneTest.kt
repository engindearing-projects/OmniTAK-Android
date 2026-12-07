package soy.engindearing.omnitak.mobile

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.Security
import javax.net.ssl.SSLContext

/**
 * A Robolectric test must leave the test process's TLS stack as the JDK has it.
 *
 * With Robolectric's Conscrypt mode on (its default on x86_64, so on the CI runner, and not on
 * an Apple Silicon Mac) the first Robolectric test puts Conscrypt in front of the JDK's security
 * providers for the whole process. The plain JVM tests that run a loopback TLS server after it
 * (TakRestApiClientFallbackTest) then failed on CI and passed on a Mac.
 * `src/test/resources/robolectric.properties` switches the mode off for the module; this test
 * fails on CI if that setting is lost.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class RobolectricLeavesTlsAloneTest {

    @Test fun `no Conscrypt provider is put in front of the JDK's`() {
        assertNull(Security.getProvider("Conscrypt"))
        assertEquals("SunJSSE", SSLContext.getInstance("TLS").provider.name)
    }
}
