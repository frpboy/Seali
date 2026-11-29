package com.frpboy.seali.ui.page.onboarding

/** Single source for the generic flavor name (build.gradle.kts productFlavors). */
const val GENERIC_FLAVOR = "generic"

/**
 * How a tour showing ended. DONE means the user walked through the guide to the last
 * page; it says nothing about whether any permission was granted. SKIPPED is only the
 * explicit "Skip tour" on page 1. INTERRUPTED is leaving via Back. All three suppress
 * automatic re-showing (no nagging); Settings > "Replay app tour" always works.
 */
enum class OnboardingResult {
    DONE,
    SKIPPED,
    INTERRUPTED,
}

/** Steps of the first-launch tour, in order: app usage first, then one permission per step. */
enum class OnboardingPage {
    WELCOME,
    ADD_LINK,
    SHARE,
    OPTIONS,
    FOLDER,
    QUEUE,
    FINISHED,
    SETTINGS,
    NOTIFICATIONS,
    BATTERY,
    FILE_ACCESS,
    INSTALL_UPDATES;

    /** Permission steps follow the usage tour. */
    val isPermissionStep: Boolean
        get() = ordinal >= NOTIFICATIONS.ordinal
}

/**
 * Pure page selection, kept free of Android types so unit tests cover it directly.
 *
 * The usage steps always appear. Each permission has its own step, only when the flavor
 * and Android version actually use it. File access (all-files) exists from API 30 and
 * only in the generic flavor; installing updates exists only in the generic flavor. The
 * play flavor never asks for either. Normal install-time permissions are never shown.
 */
fun onboardingPages(sdkInt: Int, isGenericFlavor: Boolean): List<OnboardingPage> = buildList {
    add(OnboardingPage.WELCOME)
    add(OnboardingPage.ADD_LINK)
    add(OnboardingPage.SHARE)
    add(OnboardingPage.OPTIONS)
    add(OnboardingPage.FOLDER)
    add(OnboardingPage.QUEUE)
    add(OnboardingPage.FINISHED)
    add(OnboardingPage.SETTINGS)
    if (sdkInt >= 33) add(OnboardingPage.NOTIFICATIONS)
    add(OnboardingPage.BATTERY)
    if (isGenericFlavor && sdkInt >= 30) add(OnboardingPage.FILE_ACCESS)
    if (isGenericFlavor) add(OnboardingPage.INSTALL_UPDATES)
}

/** What the primary button of a step does. */
enum class PrimaryAction {
    /** Plain navigation: Next, or Done on the last step. */
    NEXT,
    /** Open the permission prompt or settings screen; the step stays put. */
    REQUEST,
}

/** Honest status line shown under a permission step, never implying more than the OS reports. */
enum class StepNote {
    NONE,
    ALREADY_ALLOWED,
    /** The system prompt was answered and the permission is still not granted. */
    NOT_ENABLED,
}

data class StepControls(val primary: PrimaryAction, val showNotNow: Boolean, val note: StepNote)

/**
 * Pure control state of a step, so the stay, refresh, granted and denied paths are JVM-tested.
 * [granted] is the OS state read on every resume; [promptAnswered] means the system prompt for
 * this step was shown and answered (only notifications use it, since Android stops re-prompting
 * after repeated denials).
 *
 * Usage steps: Next only. Permission steps: granted -> Next with "already allowed"; answered
 * but not granted -> Next with "not enabled" (no silent pass, no endless re-prompt); otherwise
 * the request button plus an explicit Not now. Launching never advances the step by itself.
 */
fun stepControls(page: OnboardingPage, granted: Boolean, promptAnswered: Boolean): StepControls =
    when {
        !page.isPermissionStep -> StepControls(PrimaryAction.NEXT, false, StepNote.NONE)
        granted -> StepControls(PrimaryAction.NEXT, false, StepNote.ALREADY_ALLOWED)
        promptAnswered -> StepControls(PrimaryAction.NEXT, false, StepNote.NOT_ENABLED)
        else -> StepControls(PrimaryAction.REQUEST, true, StepNote.NONE)
    }

/** How the battery step asks Android. Pure so JVM tests cover the choice. */
enum class BatteryRoute { DIRECT_REQUEST, SETTINGS_LIST }

/**
 * The per-app "always run in the background" question is used only once, and only when this
 * build declares REQUEST_IGNORE_BATTERY_OPTIMIZATIONS (generic flavor only; Google Play policy
 * restricts it and the play manifest removes it). After it was asked once, and in every build
 * without the declaration, the step opens the system battery list.
 */
fun batteryRouteFor(declaresDirectRequest: Boolean, alreadyAsked: Boolean): BatteryRoute =
    if (declaresDirectRequest && !alreadyAsked) BatteryRoute.DIRECT_REQUEST else BatteryRoute.SETTINGS_LIST
