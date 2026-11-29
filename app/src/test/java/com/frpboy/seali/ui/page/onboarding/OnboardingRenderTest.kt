package com.frpboy.seali.ui.page.onboarding

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.assertIsDisplayed
import com.frpboy.seali.R
import com.frpboy.seali.download.DownloaderV2
import com.frpboy.seali.ui.theme.SealTheme
import java.io.File
import java.io.FileOutputStream
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Robolectric instantiates every manifest receiver, and NotificationActionReceiver reads Koin in its
 * constructor. This stand-in Application starts Koin with an inert DownloaderV2 so that instantiation
 * succeeds. The inert proxy is never called by the render test; no app logic runs.
 */
class RenderTestApplication : android.app.Application() {
    init {
        if (GlobalContext.getOrNull() == null) {
            startKoin {
                modules(
                    module {
                        single<DownloaderV2> {
                            java.lang.reflect.Proxy.newProxyInstance(
                                DownloaderV2::class.java.classLoader,
                                arrayOf(DownloaderV2::class.java),
                            ) { _, _, _ -> null } as DownloaderV2
                        }
                    }
                )
            }
        }
    }
}

/**
 * RENDER, NOT DEVICE. Draws the real [OnboardingStepScreen] and [PageAction] on the JVM at phone
 * width (360x780 dp) with Robolectric native graphics and writes PNGs to app/build/render. It
 * proves layout and wording of each state. Limits, stated so nobody over-reads the pictures:
 * - It draws the screen body, not the Dialog window (no window chrome, scrim or animation).
 * - Insets are zero here (no status/navigation bar), so real padding is not shown.
 * - Fonts are the Robolectric/host fonts, not the phone's; wrapping can differ on a device.
 * - State is injected. The stateful wiring (rememberSaveable, resume re-read, OS permission
 *   reads, launchers, settings intents, OEM screens) is NOT exercised.
 * It runs only when SEALI_RENDER is set (the render workflow), so normal unit runs skip it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xxhdpi", application = RenderTestApplication::class)
class OnboardingRenderTest {
    @After fun stopKoinAfter() { stopKoin() }

    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private data class Shot(
        val name: String,
        val page: OnboardingPage,
        val granted: Boolean = false,
        val promptAnswered: Boolean = false,
        val dark: Boolean = false,
        val fontScale: Float = 1f,
        val launchFailed: Boolean = false,
    )

    private val methods = mutableListOf<String>()

    private val pages = onboardingPages(sdkInt = 34, isGenericFlavor = true)

    private fun shots(): List<Shot> = buildList {
        pages.forEach { add(Shot("${it.name.lowercase()}-light", it)) }
        pages.forEach { add(Shot("${it.name.lowercase()}-dark", it, dark = true)) }
        add(Shot("notifications-denied-light", OnboardingPage.NOTIFICATIONS, promptAnswered = true))
        add(Shot("battery-granted-light", OnboardingPage.BATTERY, granted = true))
        add(Shot("file_access-granted-light", OnboardingPage.FILE_ACCESS, granted = true))
        add(Shot("install_updates-launchfailed-light", OnboardingPage.INSTALL_UPDATES, launchFailed = true))
        add(Shot("options-largetext-light", OnboardingPage.OPTIONS, fontScale = 1.6f))
        add(Shot("file_access-largetext-dark", OnboardingPage.FILE_ACCESS, dark = true, fontScale = 1.6f))
        add(Shot("queue-largetext-light", OnboardingPage.QUEUE, fontScale = 1.6f))
    }


    /** Compose capture first; if Robolectric's redraw wait times out, draw the real view tree directly. */
    private fun snapshot(name: String): android.graphics.Bitmap {
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        try {
            val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
            methods.add("$name: compose-captureToImage")
            return bmp
        } catch (e: Throwable) {
            methods.add("$name: direct-view-draw (captureToImage failed: ${e.javaClass.simpleName})")
        }
        val view = rule.activity.window.decorView
        val w = view.width.takeIf { it > 0 } ?: 1080
        val h = view.height.takeIf { it > 0 } ?: 2340
        val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        return bmp
    }

    private fun distinctColors(bmp: android.graphics.Bitmap): Int {
        val seen = HashSet<Int>()
        val stepX = maxOf(1, bmp.width / 60)
        val stepY = maxOf(1, bmp.height / 120)
        var y = 0
        while (y < bmp.height) {
            var x = 0
            while (x < bmp.width) { seen.add(bmp.getPixel(x, y)); x += stepX }
            y += stepY
        }
        return seen.size
    }

    @Test
    fun renderEveryStepAndState() {
        assumeTrue("render lane only", System.getenv("SEALI_RENDER") != null)
        val all = shots()
        var current by mutableStateOf(all.first())
        rule.setContent {
            val s = current
            val index = pages.indexOf(s.page)
            val controls = stepControls(s.page, s.granted, s.promptAnswered)
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, s.fontScale)) {
                SealTheme(darkTheme = s.dark) {
                    OnboardingStepScreen(
                        page = s.page,
                        pageIndex = index,
                        pageCount = pages.size,
                        controls = controls,
                        launchFailed = s.launchFailed,
                        isLast = index == pages.lastIndex,
                        onSkip = {},
                        onNotNow = {},
                        onBack = {},
                        advance = {},
                        onPromptAnswered = {},
                        onLaunchFailed = {},
                    )
                }
            }
        }
        val outDir = File(System.getProperty("seali.render.dir") ?: "build/render").apply { mkdirs() }
        val activity = rule.activity
        all.forEachIndexed { i, s ->
            current = s
            rule.waitForIdle()
            val index = pages.indexOf(s.page)
            // Deterministic content checks next to the picture.
            rule.onNodeWithText(activity.getString(R.string.onboarding_step_of, index + 1, pages.size)).assertIsDisplayed()
            val controls = stepControls(s.page, s.granted, s.promptAnswered)
            val primary =
                if (controls.primary == PrimaryAction.NEXT) {
                    if (index == pages.lastIndex) R.string.onboarding_done else R.string.onboarding_next
                } else {
                    when (s.page) {
                        OnboardingPage.NOTIFICATIONS -> R.string.onboarding_allow_notifications
                        OnboardingPage.BATTERY -> R.string.open_settings
                        OnboardingPage.FILE_ACCESS -> R.string.onboarding_allow_files
                        OnboardingPage.INSTALL_UPDATES -> R.string.onboarding_allow_updates
                        else -> R.string.onboarding_next
                    }
                }
            rule.onNodeWithText(activity.getString(primary)).assertIsDisplayed()
            if (controls.showNotNow) rule.onNodeWithText(activity.getString(R.string.onboarding_not_now)).assertIsDisplayed()
            if (controls.note == StepNote.ALREADY_ALLOWED) {
                val already = if (s.page == OnboardingPage.BATTERY) R.string.onboarding_battery_already else R.string.onboarding_permission_already
                rule.onNodeWithText(activity.getString(already)).assertIsDisplayed()
            }
            if (s.launchFailed) {
                rule.onNodeWithText(activity.getString(R.string.onboarding_settings_launch_failed)).assertIsDisplayed()
            }
            if (s.page == OnboardingPage.NOTIFICATIONS && s.promptAnswered) {
                rule.onNodeWithText(activity.getString(R.string.onboarding_not_enabled)).assertIsDisplayed()
            }
            val file = File(outDir, "%02d-%s.png".format(i + 1, s.name))
            val bitmap = snapshot(s.name)
            assertTrue("render of ${s.name} is blank", distinctColors(bitmap) >= 4)
            FileOutputStream(file).use { out ->
                val ok = bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                assertTrue("PNG encode failed for ${s.name}", ok)
            }
            assertTrue("empty render for ${s.name}", file.length() > 2000)
        }
        File(outDir, "capture-methods.txt").appendText(methods.joinToString("\n", postfix = "\n"))
    }

    /**
     * RENDER, NOT DEVICE. Draws the About page's privacy-policy row in both states on the JVM:
     * the GitHub-build error-notice wording and the plain link row used by Play, F-Droid and debug
     * builds. The condition that picks the state (non-blank DSN and not a debug build) is NOT
     * exercised here; both states are injected. No reporting code runs.
     */
    @Test
    fun renderAboutPrivacyRows() {
        assumeTrue("render lane only", System.getenv("SEALI_RENDER") != null)
        rule.setContent {
            SealTheme(darkTheme = false) {
                androidx.compose.foundation.layout.Column {
                    com.frpboy.seali.ui.page.settings.about.PrivacyPolicyRow(showErrorNotice = true) {}
                    com.frpboy.seali.ui.page.settings.about.PrivacyPolicyRow(showErrorNotice = false) {}
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText(rule.activity.getString(R.string.privacy_policy_error_notice_desc)).assertIsDisplayed()
        val outDir = File(System.getProperty("seali.render.dir") ?: "build/render").apply { mkdirs() }
        val bitmap = snapshot("about-privacy-rows")
        assertTrue("render of about rows is blank", distinctColors(bitmap) >= 4)
        val file = File(outDir, "90-about-privacy-rows-light.png")
        FileOutputStream(file).use { out ->
            assertTrue("PNG encode failed", bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out))
        }
        assertTrue("empty about render", file.length() > 2000)
        File(outDir, "capture-methods.txt").appendText(methods.joinToString("\n", postfix = "\n"))
    }
}
