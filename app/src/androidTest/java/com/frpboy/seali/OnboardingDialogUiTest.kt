package com.frpboy.seali

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.frpboy.seali.ui.page.onboarding.OnboardingDialog
import com.frpboy.seali.ui.page.onboarding.OnboardingResult
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * Navigation and dismissal smoke tests for the first-launch tour. Page
 * SELECTION (which pages exist per API level and flavor) is JVM-covered in
 * OnboardingEligibilityTest; permission prompts and settings intents are not exercised
 * here (their buttons open real system UI). "Not now" is used to advance past those
 * pages. This proves navigation and the outcome contract (DONE/SKIPPED/INTERRUPTED) only, not the
 * permission flows.
 */
class OnboardingDialogUiTest {
    @get:Rule val compose = createComposeRule()

    private fun s(id: Int) =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    @Test
    fun skipOnWelcomeDeclines() {
        var finished: OnboardingResult? = null
        compose.setContent { MaterialTheme { OnboardingDialog(onFinished = { finished = it }) } }
        compose.onNodeWithText(s(R.string.onboarding_welcome_title)).assertIsDisplayed()
        compose.onNodeWithText(s(R.string.onboarding_skip)).assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals(OnboardingResult.SKIPPED, finished)
    }

    @Test
    fun backOnWelcomeInterrupts() {
        var finished: OnboardingResult? = null
        compose.setContent { MaterialTheme { OnboardingDialog(onFinished = { finished = it }) } }
        compose.onNodeWithText(s(R.string.onboarding_welcome_title)).assertIsDisplayed()
        Espresso.pressBack()
        compose.waitForIdle()
        assertEquals(OnboardingResult.INTERRUPTED, finished)
    }

    @Test
    fun backOnLaterPageInterrupts() {
        var finished: OnboardingResult? = null
        compose.setContent { MaterialTheme { OnboardingDialog(onFinished = { finished = it }) } }
        compose.onNodeWithText(s(R.string.onboarding_next)).assertIsDisplayed().performClick()
        compose.waitForIdle()
        Espresso.pressBack()
        compose.waitForIdle()
        assertEquals(OnboardingResult.INTERRUPTED, finished)
    }

    @Test
    fun nextThroughAllPagesCompletes() {
        var finished: OnboardingResult? = null
        compose.setContent { MaterialTheme { OnboardingDialog(onFinished = { finished = it }) } }
        compose.onNodeWithText(s(R.string.onboarding_welcome_title)).assertIsDisplayed()
        // Advance every step without opening system UI: "Next" on usage steps, "Not now" on
        // permission steps, "Next"/"Done" if the OS already grants a permission.
        val total =
            com.frpboy.seali.ui.page.onboarding
                .onboardingPages(
                    android.os.Build.VERSION.SDK_INT,
                    BuildConfig.FLAVOR == com.frpboy.seali.ui.page.onboarding.GENERIC_FLAVOR,
                )
                .size
        repeat(total) {
            compose.waitForIdle()
            val labels = listOf(R.string.onboarding_not_now, R.string.onboarding_next, R.string.onboarding_done)
            val node =
                labels.firstNotNullOfOrNull { id ->
                    compose.onAllNodesWithText(s(id)).takeIf { it.fetchSemanticsNodes().isNotEmpty() }
                }
            node!![0].performClick()
        }
        compose.waitForIdle()
        assertEquals(OnboardingResult.DONE, finished)
    }
}
