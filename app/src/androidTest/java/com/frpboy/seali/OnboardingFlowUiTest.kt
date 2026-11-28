package com.frpboy.seali

import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodes
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.printToLog
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.frpboy.seali.ui.page.onboarding.OnboardingController
import com.frpboy.seali.ui.page.onboarding.OnboardingPage
import com.frpboy.seali.util.ONBOARDING_AUTO_SHOW_ELIGIBLE
import com.frpboy.seali.util.PreferenceUtil
import com.frpboy.seali.util.PreferenceUtil.getUiStyle
import com.frpboy.seali.util.PreferenceUtil.updateUiStyle
import com.frpboy.seali.util.UI_STYLE
import com.frpboy.seali.util.UI_STYLE_V2
import java.io.File
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * AppEntry-level onboarding coverage against the real MainActivity. Covers what
 * OnboardingDialogUiTest (isolated dialog) cannot: auto-show gating at app entry
 * and the Settings "Replay app tour" path. Requires the normal-init lane (the
 * default FunctionalEngineMigrationTest.skipAppEngineInit=false runtime; these
 * tests never touch the engine installation).
 *
 * Fixture seam: eligibility/outcome state is seeded through the same persisted
 * flags the production code reads, before the activity launches. This is
 * UI/gating coverage only, NOT OS fresh-install detection: real
 * firstInstallTime/lastUpdateTime behavior is covered by the JVM
 * OnboardingEligibilityTest pure functions. All mutated preferences are restored
 * in @After.
 *
 * Visual evidence: the default Firebase Test Lab run records a video; each tour
 * page is held ~1.2s so the video contains a frame of every page. The run
 * report must link inspected frames per page; if a page is missing from the
 * video, that page has no visual artifact and the report must say so.
 */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalTestApi::class)
class OnboardingFlowUiTest {

    @get:Rule
    val compose = createEmptyComposeRule<ComponentActivity>()

    private val targetContext
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val prevEligibility = mutableListOf<String?>()
    private val prevOutcomes = mutableListOf<String?>()
    private var prevUiStyle: Int? = null

    private fun s(id: Int) = targetContext.getString(id)

    @Before
    fun saveFlags() {
        prevEligibility += PreferenceUtil.getString(ONBOARDING_AUTO_SHOW_ELIGIBLE)
        OnboardingPage.entries.forEach { prevOutcomes += PreferenceUtil.getString(it.outcomeKey) }
        // The drawer selectors below exist only in the V2 layout
        // (show_navigation_drawer is used by DownloadPageV2); pin it explicitly
        // so a non-default classic pref cannot silently break the tests.
        prevUiStyle = getUiStyle()
        updateUiStyle(UI_STYLE_V2)
    }

    @After
    fun restoreFlags() {
        prevUiStyle?.let { updateUiStyle(it) }
        prevEligibility.forEach { setOrClear(ONBOARDING_AUTO_SHOW_ELIGIBLE, it) }
        OnboardingPage.entries.zip(prevOutcomes).forEach { (page, value) ->
            setOrClear(page.outcomeKey, value)
        }
    }

    private fun setOrClear(key: String, value: String?) {
        if (value == null) {
            PreferenceUtil.removeKey(key)
        } else {
            PreferenceUtil.encodeString(key, value)
        }
    }

    /**
     * Positive engine-init proof for this process: App writes
     * filesDir/seali-init-status ("OK pid=<pid>") only after
     * FunctionalEngine.install, YoutubeDL.init, verifyRecoveredEngine and
     * FFmpeg.init all complete. Anything else (missing, "ERROR ...", wrong pid,
     * or a partial write) fails with the observed content in the message.
     */
    private fun assertEngineInitOk(timeoutMs: Long = 240_000) {
        val statusFile = File(targetContext.filesDir, "seali-init-status")
        val deadline = System.currentTimeMillis() + timeoutMs
        var content: String? = null
        while (System.currentTimeMillis() < deadline) {
            if (statusFile.exists()) {
                content = statusFile.readText()
                break
            }
            Thread.sleep(1_000)
        }
        assertNotNull("seali-init-status never appeared within ${timeoutMs}ms", content)
        assertTrue(
            "unexpected seali-init-status content: $content",
            content!!.startsWith("OK pid=${android.os.Process.myPid()}"),
        )
    }

    private inline fun withDiagnostics(block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            // Other startup UI (AppUpdater/YtdlpUpdater dialogs, network checks)
            // can interfere on a real run; dump the semantics tree so a failure
            // is diagnosable as an environment interaction vs a tour bug.
            Log.e(TAG, "onboarding flow test failed, dumping semantics tree", t)
            runCatching { compose.onRoot(useUnmergedTree = true).printToLog(TAG) }
            throw t
        }
    }

    private fun openDrawerAndGoToSettings() {
        compose.waitUntil(10_000) {
            compose
                .onAllNodes(hasClickAction() and hasContentDescription(s(R.string.show_navigation_drawer)))
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription(s(R.string.show_navigation_drawer)).performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(s(R.string.settings)).fetchSemanticsNodes().isNotEmpty()
        }
        compose
            .onAllNodesWithText(s(R.string.settings))
            .filterToOne(hasClickAction())
            .performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(s(R.string.general_settings)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun freshInstallAutoShowsAndWalksEveryPage() = withDiagnostics {
        PreferenceUtil.encodeString(ONBOARDING_AUTO_SHOW_ELIGIBLE, ELIGIBLE)
        OnboardingPage.entries.forEach { PreferenceUtil.removeKey(it.outcomeKey) }

        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasText(s(OnboardingPage.WELCOME.title))).fetchSemanticsNodes().isNotEmpty()
            }
            Thread.sleep(1_200) // let the FTL video capture this page

            val notificationsSeen = hasNodeWithText(s(OnboardingPage.NOTIFICATIONS.title))
            val storageSeen = hasNodeWithText(s(OnboardingPage.STORAGE.title))
            if (notificationsSeen) {
                assertPage(OnboardingPage.NOTIFICATIONS)
                advanceWithNotNow()
            }
            assertPage(OnboardingPage.BATTERY)
            advanceWithNotNow()
            if (storageSeen) {
                assertPage(OnboardingPage.STORAGE)
                advanceWithNotNow()
            }

            // All pages visited: DONE is persisted by the battery advance
            // (which jumps to END) or the storage advance.
            compose.waitUntil(10_000) {
                PreferenceUtil.getString(OnboardingPage.BATTERY.outcomeKey) != null ||
                    PreferenceUtil.getString(OnboardingPage.STORAGE.outcomeKey) != null
            }
            assertEngineInitOk()
            // App UI reached: the drawer affordance exists on the main page.
            compose.onNodeWithContentDescription(s(R.string.show_navigation_drawer)).assertIsDisplayed()
        }
    }

    @Test
    fun settingsReplayShowsTourAgainAfterDone() = withDiagnostics {
        PreferenceUtil.encodeString(ONBOARDING_AUTO_SHOW_ELIGIBLE, ELIGIBLE)
        OnboardingPage.entries.forEach {
            PreferenceUtil.encodeString(it.outcomeKey, OnboardingController.OUTCOME_DONE)
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            // DONE must suppress auto-show: the app UI is reached directly.
            compose.waitUntil(10_000) {
                compose
                    .onAllNodes(hasClickAction() and hasContentDescription(s(R.string.show_navigation_drawer)))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText(s(OnboardingPage.WELCOME.title)).assertDoesNotExist()

            openDrawerAndGoToSettings()

            // Scroll the Settings list (the scrollable containing the "General"
            // section, not the drawer or a transitioning destination) to the
            // replay item, then replay.
            val settingsList = compose
                .onAllNodes(hasScrollAction() and hasAnyDescendant(hasText(s(R.string.general_settings))))
                .filterToOne(hasClickAction().not())
            settingsList.performScrollToNode(hasText(s(R.string.replay_app_tour)))
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText(s(R.string.replay_app_tour)).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText(s(R.string.replay_app_tour)).performClick()

            compose.waitUntil(10_000) {
                compose.onAllNodes(hasText(s(OnboardingPage.WELCOME.title))).fetchSemanticsNodes().isNotEmpty()
            }
            Thread.sleep(1_200) // let the FTL video capture the replayed page
            compose.onNodeWithText(s(R.string.skip_tour)).performClick()

            compose.waitUntil(10_000) {
                PreferenceUtil.getString(OnboardingPage.WELCOME.outcomeKey) ==
                    OnboardingController.OUTCOME_DECLINED
            }
        }
    }

    private fun hasNodeWithText(text: String): Boolean =
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun assertPage(page: OnboardingPage) {
        compose.onNodeWithText(s(page.title)).assertIsDisplayed()
        Thread.sleep(1_200) // let the FTL video capture this page
    }

    private fun advanceWithNotNow() {
        compose.onNodeWithText(s(R.string.not_now)).performClick()
        compose.waitForIdle()
    }

    private companion object {
        const val TAG = "OnboardingFlowUiTest"
        const val ELIGIBLE = "1"
    }
}
