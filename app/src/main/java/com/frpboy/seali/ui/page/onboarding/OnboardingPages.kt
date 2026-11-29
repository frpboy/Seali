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
