package com.frpboy.seali

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.frpboy.seali.util.CrashReporting
import com.frpboy.seali.util.FixedEventTransport
import io.sentry.Sentry
import java.net.HttpURLConnection
import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * OPT-IN receipt run, default offline: skipped unless SEALI_SENTRY_RECEIPT is set in the
 * environment. It runs the real CrashReporting.init (SentryAndroid.init) and capture() path
 * under Robolectric and lets the real FixedEventTransport POST ONE fixed generic event, which
 * carries environment "test", to the DSN compiled into this build. It must be built with
 * -PSEALI_SENTRY_TEST_RECEIPT=true. It records the HTTP status of that one POST. A 2xx proves
 * HTTP acceptance only, not that the event is visible in the Sentry project. JVM run, not a device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SentryReceiptRunTest {
    @Test
    fun oneTestEnvironmentEventReachesTheEndpoint() {
        assumeTrue("opt-in receipt run only", System.getenv("SEALI_SENTRY_RECEIPT") != null)
        assertTrue("build must be made with -PSEALI_SENTRY_TEST_RECEIPT=true", BuildConfig.SEALI_SENTRY_TEST_RECEIPT)
        assertTrue("debug build expected", BuildConfig.DEBUG)
        assertTrue("DSN must be non-blank in this flavor", BuildConfig.SEALI_SENTRY_DSN.isNotBlank())
        FixedEventTransport.resetForTests()
        val connections = mutableListOf<HttpURLConnection>()
        val original = FixedEventTransport.connectionFactory
        FixedEventTransport.connectionFactory = { url ->
            original(url).also { connections.add(it) }
        }
        val context = ApplicationProvider.getApplicationContext<Context>()
        CrashReporting.init(context)
        val sentAtMs = System.currentTimeMillis()
        CrashReporting.capture(RuntimeException("receipt run, content is discarded by the boundary"))
        Sentry.flush(20_000)
        val deadline = System.currentTimeMillis() + 20_000
        while (connections.isEmpty() && System.currentTimeMillis() < deadline) Thread.sleep(100)
        assertEquals("exactly one POST expected", 1, connections.size)
        val code = connections[0].responseCode
        val host = URI(connections[0].url.toString()).host
        println("SENTRY_RECEIPT_RESULT posts=${connections.size} http=$code host=$host env=test release=${BuildConfig.VERSION_NAME}+${BuildConfig.VERSION_CODE} sent_epoch_ms=$sentAtMs")
        assertTrue("expected 2xx, got $code", code in 200..299)
        FixedEventTransport.connectionFactory = original
    }
}
