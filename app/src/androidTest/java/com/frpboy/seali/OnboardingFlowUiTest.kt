package com.frpboy.seali

import android.os.Build
import android.util.Log
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.printToLog
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.frpboy.seali.ui.page.onboarding.GENERIC_FLAVOR
import com.frpboy.seali.ui.page.onboarding.onboardingPages
import com.frpboy.seali.util.ONBOARDING_AUTO_SHOW_ELIGIBLE
import com.frpboy.seali.util.ONBOARDING_DECLINED
import com.frpboy.seali.util.ONBOARDING_DONE
import com.frpboy.seali.util.ONBOARDING_INTERRUPTED
import com.frpboy.seali.util.OnboardingEligibility
import com.frpboy.seali.util.PreferenceUtil.getBoolean
import com.frpboy.seali.util.PreferenceUtil.getInt
import com.frpboy.seali.util.PreferenceUtil.getUiStyle
import com.frpboy.seali.util.PreferenceUtil.updateBoolean
import com.frpboy.seali.util.PreferenceUtil.updateInt
import com.frpboy.seali.util.PreferenceUtil.updateUiStyle
import com.frpboy.seali.util.UI_STYLE_V2
import java.io.File
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * AppEntry-level flow tests for the first-launch tour, driving the real MainActivity
 * in the normal-init lane (never the migration skip lane; app init must run).
 *
 * Fixture seam: the persisted onboarding flags themselves. Setting
 * ONBOARDING_AUTO_SHOW_ELIGIBLE to ELIGIBLE exercises the gating below the
 * PackageManager install-evidence seam (that seam is JVM-covered in
 * OnboardingEligibilityTest); it does not weaken any assertion. Every run restores
 * the prior persisted values, so no test leaves fixture state behind.
 *
 * Visual evidence: FTL records video by default; the per-page sleeps exist so each
 * page and the post-tour UI are actually visible in captured frames. The run report
 * must link inspected frames per page; a page missing from the video has no visual
 * artifact and the report must say so. Any pass here is a real-activity pass on the
 * device/API named in the run report. The API 33+ notifications page only appears
 * when the run device is API 33+; an API 28 run cannot cover it and the report must
 * say so.
 */
class OnboardingFlowUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    private fun s(id: Int) =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    private data class SavedFlags(
        val done: Boolean,
        val declined: Boolean,
        val interrupted: Boolean,
        val eligible: Int,
        val uiStyle: Int?,
    )

    private lateinit var saved: SavedFlags

    @Before
    fun saveFlags() {
        saved =
            SavedFlags(
                done = ONBOARDING_DONE.getBoolean(),
                declined = ONBOARDING_DECLINED.getBoolean(),
                interrupted = ONBOARDING_INTERRUPTED.getBoolean(),
                eligible = ONBOARDING_AUTO_SHOW_ELIGIBLE.getInt(),
                uiStyle = getUiStyle(),
            )
        // The drawer affordance (show_navigation_drawer) exists only in the V2
        // layout; pin it so a non-default classic pref cannot break the tests.
        updateUiStyle(UI_STYLE_V2)
    }

    @After
    fun restoreFlags() {
        ONBOARDING_DONE.updateBoolean(saved.done)
        ONBOARDING_DECLINED.updateBoolean(saved.declined)
        ONBOARDING_INTERRUPTED.updateBoolean(saved.interrupted)
        ONBOARDING_AUTO_SHOW_ELIGIBLE.updateInt(saved.eligible)
        saved.uiStyle?.let { updateUiStyle(it) }
    }

    private fun setFixture(done: Boolean, eligible: Int) {
        ONBOARDING_DONE.updateBoolean(done)
        ONBOARDING_DECLINED.updateBoolean(false)
        ONBOARDING_INTERRUPTED.updateBoolean(false)
        ONBOARDING_AUTO_SHOW_ELIGIBLE.updateInt(eligible)
    }

    /**
     * Positive engine-init proof for this process: App writes
     * filesDir/seali-init-status ("OK pid=<pid>") only after FunctionalEngine.install,
     * YoutubeDL.init, verifyRecoveredEngine, FFmpeg.init and deleteOutdatedApk all
     * complete inside the same try. Polls until the file carries a complete
     * "OK pid="/"ERROR pid=" line (a mid-write read could see a partial string),
     * then asserts the OK line for this process.
     */
    private fun assertEngineInitOk(timeoutMs: Long = 240_000) {
        val statusFile =
            File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "seali-init-status")
        val myPid = android.os.Process.myPid()
        val deadline = System.currentTimeMillis() + timeoutMs
        var content: String? = null
        while (System.currentTimeMillis() < deadline) {
            if (statusFile.exists()) {
                val text = statusFile.readText()
                if (text.startsWith("OK pid=") || text.startsWith("ERROR pid=")) {
                    content = text
                    break
                }
            }
            Thread.sleep(1_000)
        }
        assertNotNull("seali-init-status never carried a complete line within ${timeoutMs}ms", content)
        assertTrue(
            "unexpected seali-init-status content: $content",
            content!!.startsWith("OK pid=$myPid"),
        )
    }

    private inline fun withDiagnostics(block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            // Other startup UI (AppUpdater/YtdlpUpdater dialogs, network checks) can
            // interfere on a real run; dump the semantics tree so a failure is
            // diagnosable as an environment interaction vs a tour regression.
            Log.e(TAG, "onboarding flow test failed, dumping semantics tree", t)
            runCatching { compose.onRoot(useUnmergedTree = true).printToLog(TAG) }
            throw t
        }
    }

    private fun openDrawerAndGoToSettings() {
        compose.onNodeWithContentDescription(s(R.string.show_navigation_drawer)).performClick()
        compose.waitUntil(10_000) {
            compose
                .onAllNodesWithText(s(R.string.settings))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        compose
            .onAllNodesWithText(s(R.string.settings))
            .filterToOne(hasClickAction())
            .performClick()
        compose.waitUntil(10_000) {
            compose
                .onAllNodesWithText(s(R.string.general_settings_desc))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    @Test
    fun freshInstallAutoShowsAndWalksEveryPage() = withDiagnostics {
        setFixture(done = false, eligible = OnboardingEligibility.ELIGIBLE)
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitUntil(20_000) {
                compose
                    .onAllNodesWithText(s(R.string.onboarding_welcome_title))
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            compose.onNodeWithText(s(R.string.onboarding_welcome_title)).assertIsDisplayed()
            Thread.sleep(1_200) // video frame of the welcome page
            // Walk every step in onboardingPages() order. Steps are identified by the unique
            // "Step n of N" marker: titles such as "Add a link" also label real app controls.
            val total =
                onboardingPages(Build.VERSION.SDK_INT, BuildConfig.FLAVOR == GENERIC_FLAVOR).size
            val usageTitles =
                listOf(
                    R.string.onboarding_welcome_title,
                    R.string.onboarding_add_title,
                    R.string.onboarding_share_title,
                    R.string.onboarding_options_title,
                    R.string.onboarding_folder_title,
                    R.string.onboarding_queue_title,
                    R.string.onboarding_finished_title,
                    R.string.onboarding_settings_title,
                )
            val permissionTitles =
                buildList {
                    if (Build.VERSION.SDK_INT >= 33) add(R.string.onboarding_notifications_title)
                    add(R.string.onboarding_battery_title)
                    if (BuildConfig.FLAVOR == GENERIC_FLAVOR && Build.VERSION.SDK_INT >= 30) {
                        add(R.string.onboarding_files_title)
                    }
                    if (BuildConfig.FLAVOR == GENERIC_FLAVOR) add(R.string.onboarding_updates_title)
                }
            val titles = usageTitles + permissionTitles
            assertTrue("page count must match onboardingPages()", titles.size == total)
            titles.forEachIndexed { i, title ->
                val marker = s(R.string.onboarding_step_of).format(i + 1, total)
                compose.waitUntil(10_000) {
                    compose.onAllNodesWithText(marker).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText(marker).assertIsDisplayed()
                assertTrue(
                    "title shown on step ${i + 1}",
                    compose.onAllNodesWithText(s(title)).fetchSemanticsNodes().isNotEmpty(),
                )
                Thread.sleep(1_200) // video frame of this step
                if (i < usageTitles.size) {
                    // Usage steps have no permission and advance with Next.
                    compose.onNodeWithText(s(R.string.onboarding_next)).performClick()
                } else {
                    // Permission steps decline with "Not now"; if the OS already grants the
                    // permission the step offers Next/Done instead, which is also asserted.
                    val notNow = compose.onAllNodesWithText(s(R.string.onboarding_not_now)).fetchSemanticsNodes()
                    if (notNow.isNotEmpty()) {
                        compose.onNodeWithText(s(R.string.onboarding_not_now)).performClick()
                    } else {
                        val label =
                            if (i == titles.lastIndex) R.string.onboarding_done else R.string.onboarding_next
                        compose.onNodeWithText(s(label)).performClick()
                    }
                }
            }
            compose.waitForIdle()
            assertTrue("DONE must persist after walking every page", ONBOARDING_DONE.getBoolean())
            assertEngineInitOk()
            Thread.sleep(800) // video frame of the app after the tour
            // App UI reached: the normal app is running after the tour.
            compose
                .onNodeWithContentDescription(s(R.string.show_navigation_drawer))
                .assertIsDisplayed()
        }
    }

    @Test
    fun settingsReplayShowsTourAgainAfterDone() = withDiagnostics {
        setFixture(done = true, eligible = OnboardingEligibility.ELIGIBLE)
        ActivityScenario.launch(MainActivity::class.java).use {
            // DONE suppresses auto-show even on an eligible install: wait for the
            // normal UI, then require the tour to be absent.
            compose.waitUntil(20_000) {
                compose
                    .onAllNodesWithContentDescription(s(R.string.show_navigation_drawer))
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            assertTrue(
                "no auto-show once DONE",
                compose
                    .onAllNodesWithText(s(R.string.onboarding_welcome_title))
                    .fetchSemanticsNodes()
                    .isEmpty(),
            )
            assertEngineInitOk()
            // The real replay path: drawer -> Settings -> "Replay app tour".
            openDrawerAndGoToSettings()
            // Scroll the Settings list: the scrollable containing the Settings-only
            // general_settings_desc text. "General" itself also labels a drawer item,
            // so it cannot identify the Settings page or its scroll container.
            compose
                .onAllNodes(hasScrollAction() and hasAnyDescendant(hasText(s(R.string.general_settings_desc))))
                .filterToOne(hasClickAction().not())
                .performScrollToNode(hasText(s(R.string.replay_app_tour)))
            compose.onNodeWithText(s(R.string.replay_app_tour)).performClick()
            compose.waitUntil(10_000) {
                compose
                    .onAllNodesWithText(s(R.string.onboarding_welcome_title))
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            compose.onNodeWithText(s(R.string.onboarding_welcome_title)).assertIsDisplayed()
            Thread.sleep(1_200) // video frame of the replayed tour
            compose.onNodeWithText(s(R.string.onboarding_skip)).performClick()
            compose.waitForIdle()
            assertTrue(
                "SKIPPED must persist when the replayed tour is declined",
                ONBOARDING_DECLINED.getBoolean(),
            )
        }
    }

    private companion object {
        const val TAG = "OnboardingFlowUiTest"
    }
}
