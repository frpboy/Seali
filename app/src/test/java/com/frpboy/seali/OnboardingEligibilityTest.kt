package com.frpboy.seali

import com.frpboy.seali.ui.page.onboarding.BatteryRoute
import com.frpboy.seali.ui.page.onboarding.OnboardingPage
import com.frpboy.seali.ui.page.onboarding.PrimaryAction
import com.frpboy.seali.ui.page.onboarding.StepControls
import com.frpboy.seali.ui.page.onboarding.StepNote
import com.frpboy.seali.ui.page.onboarding.batteryRouteFor
import com.frpboy.seali.ui.page.onboarding.stepControls
import com.frpboy.seali.ui.page.onboarding.onboardingPages
import com.frpboy.seali.util.OnboardingEligibility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingEligibilityTest {

    @Test
    fun `fresh install has equal install and update timestamps`() {
        assertTrue(OnboardingEligibility.isFreshInstall(1_700_000_000_000L, 1_700_000_000_000L))
    }

    @Test
    fun `fresh install within tolerance still counts`() {
        assertTrue(
            OnboardingEligibility.isFreshInstall(1_700_000_000_000L, 1_700_000_030_000L)
        )
    }

    @Test
    fun `upgraded install is not fresh`() {
        assertFalse(
            OnboardingEligibility.isFreshInstall(1_700_000_000_000L, 1_700_100_000_000L)
        )
    }

    @Test
    fun `persisted answer is never recomputed even if timestamps change later`() {
        // Eligible install later updates: stays eligible (its first launch was still fresh).
        assertEquals(
            OnboardingEligibility.ELIGIBLE,
            OnboardingEligibility.resolveEligibility(
                OnboardingEligibility.ELIGIBLE,
                firstInstallTimeMs = 1_700_000_000_000L,
                lastUpdateTimeMs = 1_700_100_000_000L,
            ),
        )
        // Existing install on a fresh-looking clock (e.g. wiped then reinstalled same day):
        // the stored answer still wins.
        assertEquals(
            OnboardingEligibility.NOT_ELIGIBLE,
            OnboardingEligibility.resolveEligibility(
                OnboardingEligibility.NOT_ELIGIBLE,
                firstInstallTimeMs = 1_700_000_000_000L,
                lastUpdateTimeMs = 1_700_000_000_000L,
            ),
        )
    }

    @Test
    fun `unknown computes from timestamps once`() {
        assertEquals(
            OnboardingEligibility.ELIGIBLE,
            OnboardingEligibility.resolveEligibility(
                OnboardingEligibility.UNKNOWN,
                firstInstallTimeMs = 1_700_000_000_000L,
                lastUpdateTimeMs = 1_700_000_000_000L,
            ),
        )
        assertEquals(
            OnboardingEligibility.NOT_ELIGIBLE,
            OnboardingEligibility.resolveEligibility(
                OnboardingEligibility.UNKNOWN,
                firstInstallTimeMs = 1_700_000_000_000L,
                lastUpdateTimeMs = 1_700_100_000_000L,
            ),
        )
    }

    @Test
    fun `auto show only for eligible installs with no recorded outcome`() {
        fun show(done: Boolean, declined: Boolean, interrupted: Boolean, eligible: Int) =
            OnboardingEligibility.shouldAutoShow(done, declined, interrupted, eligible)

        assertTrue(
            show(done = false, declined = false, interrupted = false, eligible = OnboardingEligibility.ELIGIBLE)
        )
        assertFalse(
            show(done = true, declined = false, interrupted = false, eligible = OnboardingEligibility.ELIGIBLE)
        )
        assertFalse(
            show(done = false, declined = true, interrupted = false, eligible = OnboardingEligibility.ELIGIBLE)
        )
        // Interrupted tours also never auto-show again (no nagging).
        assertFalse(
            show(done = false, declined = false, interrupted = true, eligible = OnboardingEligibility.ELIGIBLE)
        )
        assertFalse(
            show(done = false, declined = false, interrupted = false, eligible = OnboardingEligibility.NOT_ELIGIBLE)
        )
        assertFalse(
            show(done = false, declined = false, interrupted = false, eligible = OnboardingEligibility.UNKNOWN)
        )
        // Restored prefs from a backup carry done/declined/interrupted across reinstalls.
        assertFalse(
            show(done = true, declined = false, interrupted = false, eligible = OnboardingEligibility.ELIGIBLE)
        )
    }

    @Test
    fun `restored eligibility answers are honored as persisted answers`() {
        // android:allowBackup is on and the backup rules do not exclude MMKV prefs, so
        // ONBOARDING_AUTO_SHOW_ELIGIBLE and the outcome flags can be restored onto a new
        // device. Chosen semantics: a restored answer is honored exactly like a locally
        // computed one (resolveEligibility never recomputes a persisted value). A
        // restored ELIGIBLE with no recorded outcome still auto-shows on the new device;
        // any restored outcome suppresses it. Documented for review.
        assertTrue(
            OnboardingEligibility.shouldAutoShow(
                done = false,
                declined = false,
                interrupted = false,
                eligible = OnboardingEligibility.resolveEligibility(
                    OnboardingEligibility.ELIGIBLE, // restored
                    firstInstallTimeMs = 2_000_000_000_000L,
                    lastUpdateTimeMs = 2_000_100_000_000L, // new device looks upgraded
                ),
            )
        )
        assertFalse(
            OnboardingEligibility.shouldAutoShow(
                done = true, // restored completion
                declined = false,
                interrupted = false,
                eligible = OnboardingEligibility.ELIGIBLE,
            )
        )
        assertFalse(
            OnboardingEligibility.shouldAutoShow(
                done = false,
                declined = true, // restored decline
                interrupted = false,
                eligible = OnboardingEligibility.ELIGIBLE,
            )
        )
        assertFalse(
            OnboardingEligibility.shouldAutoShow(
                done = false,
                declined = false,
                interrupted = true, // restored interruption
                eligible = OnboardingEligibility.ELIGIBLE,
            )
        )
    }

    private val usage =
        listOf(
            OnboardingPage.WELCOME,
            OnboardingPage.ADD_LINK,
            OnboardingPage.SHARE,
            OnboardingPage.OPTIONS,
            OnboardingPage.FOLDER,
            OnboardingPage.QUEUE,
            OnboardingPage.FINISHED,
            OnboardingPage.SETTINGS,
        )

    @Test
    fun `play flavor on API 28 shows usage tour then battery only`() {
        assertEquals(usage + OnboardingPage.BATTERY, onboardingPages(sdkInt = 28, isGenericFlavor = false))
    }

    @Test
    fun `play flavor on API 33 adds notifications but never file access or installs`() {
        assertEquals(
            usage + listOf(OnboardingPage.NOTIFICATIONS, OnboardingPage.BATTERY),
            onboardingPages(sdkInt = 33, isGenericFlavor = false),
        )
        val play = onboardingPages(34, false)
        assertFalse(play.contains(OnboardingPage.FILE_ACCESS))
        assertFalse(play.contains(OnboardingPage.INSTALL_UPDATES))
    }

    @Test
    fun `generic flavor gives file access and installing updates their own steps`() {
        assertEquals(
            usage +
                listOf(
                    OnboardingPage.NOTIFICATIONS,
                    OnboardingPage.BATTERY,
                    OnboardingPage.FILE_ACCESS,
                    OnboardingPage.INSTALL_UPDATES,
                ),
            onboardingPages(sdkInt = 34, isGenericFlavor = true),
        )
        // All-files access does not exist before API 30; installing updates still does.
        assertEquals(
            usage + listOf(OnboardingPage.BATTERY, OnboardingPage.INSTALL_UPDATES),
            onboardingPages(sdkInt = 28, isGenericFlavor = true),
        )
    }

    @Test
    fun `only the permission steps are marked as permission steps`() {
        val perms =
            OnboardingPage.entries.filter { it.isPermissionStep }
        assertEquals(
            listOf(
                OnboardingPage.NOTIFICATIONS,
                OnboardingPage.BATTERY,
                OnboardingPage.FILE_ACCESS,
                OnboardingPage.INSTALL_UPDATES,
            ),
            perms,
        )
    }

    @Test
    fun `usage steps only offer Next and never a Not now`() {
        usage.forEach {
            assertEquals(
                StepControls(PrimaryAction.NEXT, false, StepNote.NONE),
                stepControls(it, granted = false, promptAnswered = false),
            )
        }
    }

    @Test
    fun `ungranted permission step requests, stays, and offers an explicit Not now`() {
        OnboardingPage.entries.filter { it.isPermissionStep }.forEach {
            assertEquals(
                StepControls(PrimaryAction.REQUEST, true, StepNote.NONE),
                stepControls(it, granted = false, promptAnswered = false),
            )
        }
    }

    @Test
    fun `returning from settings with the permission granted turns the step into Next`() {
        val page = OnboardingPage.INSTALL_UPDATES
        val before = stepControls(page, granted = false, promptAnswered = false)
        val afterResume = stepControls(page, granted = true, promptAnswered = false)
        assertEquals(PrimaryAction.REQUEST, before.primary)
        assertEquals(StepControls(PrimaryAction.NEXT, false, StepNote.ALREADY_ALLOWED), afterResume)
    }

    @Test
    fun `returning from settings still not granted keeps the request and Not now`() {
        val page = OnboardingPage.BATTERY
        assertEquals(
            StepControls(PrimaryAction.REQUEST, true, StepNote.NONE),
            stepControls(page, granted = false, promptAnswered = false),
        )
    }

    @Test
    fun `denied notification prompt says not enabled and never claims it is allowed`() {
        val c = stepControls(OnboardingPage.NOTIFICATIONS, granted = false, promptAnswered = true)
        assertEquals(StepControls(PrimaryAction.NEXT, false, StepNote.NOT_ENABLED), c)
    }

    @Test
    fun `granted notification prompt is reported as allowed`() {
        val c = stepControls(OnboardingPage.NOTIFICATIONS, granted = true, promptAnswered = true)
        assertEquals(StepNote.ALREADY_ALLOWED, c.note)
    }

    @Test
    fun `battery step asks the per-app question once then offers the list`() {
        assertEquals(BatteryRoute.DIRECT_REQUEST, batteryRouteFor(declaresDirectRequest = true, alreadyAsked = false))
        assertEquals(BatteryRoute.SETTINGS_LIST, batteryRouteFor(declaresDirectRequest = true, alreadyAsked = true))
        assertEquals(BatteryRoute.SETTINGS_LIST, batteryRouteFor(declaresDirectRequest = false, alreadyAsked = false))
        assertEquals(BatteryRoute.SETTINGS_LIST, batteryRouteFor(declaresDirectRequest = false, alreadyAsked = true))
    }
}
