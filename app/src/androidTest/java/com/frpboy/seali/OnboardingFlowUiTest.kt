package com.frpboy.seali

import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodes
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.frpboy.seali.ui.page.onboarding.GENERIC_FLAVOR
import com.frpboy.seali.util.ONBOARDING_AUTO_SHOW_ELIGIBLE
import com.frpboy.seali.util.ONBOARDING_DECLINED
import com.frpboy.seali.util.ONBOARDING_DONE
import com.frpboy.seali.util.ONBOARDING_INTERRUPTED
import com.frpboy.seali.util.OnboardingEligibility
import com.frpboy.seali.util.PreferenceUtil.getBoolean
import com.frpboy.seali.util.PreferenceUtil.getInt
import com.frpboy.seali.util.PreferenceUtil.updateBoolean
import com.frpboy.seali.util.PreferenceUtil.updateInt
import org.junit.After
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
 * page and the post-tour UI are actually visible in captured frames. Any pass here
 * is a real-activity pass on the device/API named in the run report. The API 33+
 * notifications page only appears when the run device is API 33+; an API 28 run
 * cannot cover it and the report must say so.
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
            )
    }

    @After
    fun restoreFlags() {
        ONBOARDING_DONE.updateBoolean(saved.done)
        ONBOARDING_DECLINED.updateBoolean(saved.declined)
        ONBOARDING_INTERRUPTED.updateBoolean(saved.interrupted)
        ONBOARDING_AUTO_SHOW_ELIGIBLE.updateInt(saved.eligible)
    }

    private fun setFixture(done: Boolean, eligible: Int) {
        ONBOARDING_DONE.updateBoolean(done)
        ONBOARDING_DECLINED.updateBoolean(false)
        ONBOARDING_INTERRUPTED.updateBoolean(false)
        ONBOARDING_AUTO_SHOW_ELIGIBLE.updateInt(eligible)
    }

    @Test
    fun freshInstallAutoShowsAndWalksEveryPage() {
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
            compose.onNodeWithText(s(R.string.onboarding_next)).performClick()
            // Pages after welcome depend on device API and flavor, mirroring
            // onboardingPages(): notifications (API 33+), battery, storage (generic).
            val remaining =
                buildList {
                    if (Build.VERSION.SDK_INT >= 33) add(R.string.onboarding_notifications_title)
                    add(R.string.onboarding_battery_title)
                    if (BuildConfig.FLAVOR == GENERIC_FLAVOR) add(R.string.onboarding_storage_title)
                }
            for (title in remaining) {
                compose.waitUntil(10_000) {
                    compose.onAllNodesWithText(s(title)).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText(s(title)).assertIsDisplayed()
                Thread.sleep(1_200) // video frame of this page
                compose.onNodeWithText(s(R.string.onboarding_not_now)).performClick()
            }
            compose.waitForIdle()
            assertTrue("DONE must persist after walking every page", ONBOARDING_DONE.getBoolean())
            Thread.sleep(800) // video frame of the app after the tour
            // Positive startup proof: the normal app UI is running after the tour.
            compose
                .onNodeWithContentDescription(s(R.string.show_navigation_drawer))
                .assertIsDisplayed()
        }
    }

    @Test
    fun settingsReplayShowsTourAgainAfterDone() {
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
            // The real replay path: drawer -> Settings -> "Replay app tour".
            compose
                .onNodeWithContentDescription(s(R.string.show_navigation_drawer))
                .performClick()
            compose.waitForIdle()
            compose.onNodeWithText(s(R.string.settings)).performClick()
            compose.waitForIdle()
            compose
                .onAllNodes(hasScrollAction())[0]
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
}
