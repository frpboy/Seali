package com.frpboy.seali.ui.page.onboarding

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.AddLink
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Settings as SettingsIcon
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.os.PowerManager
import android.os.Environment
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Downloading
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.frpboy.seali.BuildConfig
import com.frpboy.seali.R

private data class StepInfo(
    val icon: ImageVector,
    val title: Int,
    val desc: Int,
    val chips: List<Int> = emptyList(),
)

private fun info(page: OnboardingPage): StepInfo =
    when (page) {
        OnboardingPage.WELCOME -> StepInfo(Icons.Outlined.FileDownload, R.string.onboarding_welcome_title, R.string.onboarding_welcome_desc)
        OnboardingPage.ADD_LINK -> StepInfo(Icons.Outlined.AddLink, R.string.onboarding_add_title, R.string.onboarding_add_desc, listOf(R.string.seali_add_link, R.string.seali_paste_link))
        OnboardingPage.SHARE -> StepInfo(Icons.Outlined.Share, R.string.onboarding_share_title, R.string.onboarding_share_desc, listOf(R.string.share))
        OnboardingPage.OPTIONS -> StepInfo(Icons.Outlined.Tune, R.string.onboarding_options_title, R.string.onboarding_options_desc, listOf(R.string.download_type, R.string.format_selection, R.string.additional_settings, R.string.download))
        OnboardingPage.FOLDER -> StepInfo(Icons.Outlined.Folder, R.string.onboarding_folder_title, R.string.onboarding_folder_desc, listOf(R.string.download_directory))
        OnboardingPage.QUEUE -> StepInfo(Icons.Outlined.Downloading, R.string.onboarding_queue_title, R.string.onboarding_queue_desc, listOf(R.string.all, R.string.status_downloading, R.string.queue_failed_or_canceled, R.string.status_completed))
        OnboardingPage.FINISHED -> StepInfo(Icons.Outlined.CheckCircle, R.string.onboarding_finished_title, R.string.onboarding_finished_desc, listOf(R.string.status_completed, R.string.downloads_history))
        OnboardingPage.SETTINGS -> StepInfo(Icons.Outlined.SettingsIcon, R.string.onboarding_settings_title, R.string.onboarding_settings_desc, listOf(R.string.settings, R.string.replay_app_tour))
        OnboardingPage.NOTIFICATIONS -> StepInfo(Icons.Outlined.Notifications, R.string.onboarding_notifications_title, R.string.onboarding_notifications_desc)
        OnboardingPage.BATTERY -> StepInfo(Icons.Outlined.BatteryChargingFull, R.string.onboarding_battery_title, R.string.onboarding_battery_desc)
        OnboardingPage.FILE_ACCESS -> StepInfo(Icons.Outlined.Storage, R.string.onboarding_files_title, R.string.onboarding_files_desc)
        OnboardingPage.INSTALL_UPDATES -> StepInfo(Icons.Outlined.SystemUpdate, R.string.onboarding_updates_title, R.string.onboarding_updates_desc)
    }

/**
 * Per-app system question. Only reached when this build declares the permission (generic flavor;
 * play removes it). Android lint's BatteryLife check flags this on purpose, because Google Play
 * restricts it; it is deliberately NOT suppressed so the warning stays visible, and the Play
 * boundary is enforced by the play manifest removal plus the merged-manifest CI check.
 */
private fun requestBatteryExemption(context: android.content.Context, pkg: Uri) {
    context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg))
}

/** True when this build's own manifest declares the per-app battery exemption request. */
@Suppress("DEPRECATION")
private fun declaresBatteryRequest(context: android.content.Context): Boolean =
    try {
        context.packageManager
            .getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_PERMISSIONS)
            .requestedPermissions
            ?.contains(android.Manifest.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS) == true
    } catch (e: Exception) {
        false
    }

/** Whether the permission behind a step is already granted, read from the OS (null = no check applies). */
private fun alreadyGranted(context: android.content.Context, page: OnboardingPage): Boolean =
    try {
        when (page) {
            OnboardingPage.BATTERY ->
                (context.getSystemService(android.content.Context.POWER_SERVICE) as PowerManager)
                    .isIgnoringBatteryOptimizations(context.packageName)
            OnboardingPage.FILE_ACCESS ->
                Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()
            OnboardingPage.INSTALL_UPDATES ->
                Build.VERSION.SDK_INT >= 26 && context.packageManager.canRequestPackageInstalls()
            OnboardingPage.NOTIFICATIONS ->
                Build.VERSION.SDK_INT < 33 ||
                    context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED
            else -> false
        }
    } catch (e: Exception) {
        false
    }

/**
 * First-launch tour as a full-screen pager: usage steps first (add or share a link, options,
 * folder, queue, finished, settings), then one permission per step. Each permission step
 * states what it is for, reads the current OS state, and reaches a system prompt or
 * settings screen only from its own button. Declining any step never blocks the app.
 * [onFinished] reports how the showing ended (see OnboardingResult).
 */
@Composable
fun OnboardingDialog(onFinished: (OnboardingResult) -> Unit) {
    val context = LocalContext.current
    val pages =
        onboardingPages(
            sdkInt = Build.VERSION.SDK_INT,
            isGenericFlavor = BuildConfig.FLAVOR == GENERIC_FLAVOR,
        )
    var pageIndex by rememberSaveable { mutableIntStateOf(0) }
    var launchFailed by rememberSaveable { mutableStateOf(false) }
    val page = pages[pageIndex]
    val isLast = pageIndex == pages.lastIndex
    val advance = {
        launchFailed = false
        if (isLast) onFinished(OnboardingResult.DONE) else pageIndex += 1
    }
    // Re-read the OS state every time the app returns from a system settings screen.
    var refreshTick by rememberSaveable { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshTick += 1
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val granted = page.isPermissionStep && refreshTick >= 0 && alreadyGranted(context, page)
    // Set once the notification prompt was answered on this step (survives rotation).
    var promptAnswered by rememberSaveable(pageIndex) { mutableStateOf(false) }
    val controls = stepControls(page, granted, promptAnswered)
    // Back = INTERRUPTED (state-honest: neither a decline nor a completion). Outside tap is off.
    Dialog(
        onDismissRequest = { onFinished(OnboardingResult.INTERRUPTED) },
        properties =
            DialogProperties(
                dismissOnBackPress = true,
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false,
            ),
    ) {
        OnboardingStepScreen(
            page = page,
            pageIndex = pageIndex,
            pageCount = pages.size,
            controls = controls,
            launchFailed = launchFailed,
            isLast = isLast,
            onSkip = { onFinished(OnboardingResult.SKIPPED) },
            onNotNow = advance,
            onBack = { launchFailed = false; pageIndex -= 1 },
            advance = advance,
            onPromptAnswered = { promptAnswered = true },
            onLaunchFailed = { launchFailed = true },
        )
    }
}

/** Stateless body of one tour step. Used by the dialog and rendered directly by the JVM render
 * test, so the pictures show the real composable, not a copy. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OnboardingStepScreen(
    page: OnboardingPage,
    pageIndex: Int,
    pageCount: Int,
    controls: StepControls,
    launchFailed: Boolean,
    isLast: Boolean,
    onSkip: () -> Unit,
    onNotNow: () -> Unit,
    onBack: () -> Unit,
    advance: () -> Unit,
    onPromptAnswered: () -> Unit,
    onLaunchFailed: () -> Unit,
) {
    val step = info(page)
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp),
        ) {
            Text(
                stringResource(R.string.onboarding_step_of, pageIndex + 1, pageCount),
                style = MaterialTheme.typography.labelLarge,
            )
            LinearProgressIndicator(
                progress = { (pageIndex + 1).toFloat() / pageCount },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(modifier = Modifier.size(72.dp), imageVector = step.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(24.dp))
                Text(stringResource(step.title), style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(12.dp))
                Text(stringResource(step.desc), style = MaterialTheme.typography.bodyLarge)
                if (step.chips.isNotEmpty()) {
                    Spacer(Modifier.height(20.dp))
                    // Plain, non-clickable labels (not controls) reusing the app's own strings.
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        step.chips.forEach {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                            ) {
                                Text(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    text = stringResource(it),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }
                }
                when (controls.note) {
                    StepNote.ALREADY_ALLOWED ->
                        Text(
                            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                            textAlign = TextAlign.Start,
                            text =
                                stringResource(
                                    if (page == OnboardingPage.BATTERY) R.string.onboarding_battery_already
                                    else R.string.onboarding_permission_already
                                ),
                            style = MaterialTheme.typography.titleSmall,
                        )
                    StepNote.NOT_ENABLED ->
                        Text(
                            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                            textAlign = TextAlign.Start,
                            text = stringResource(R.string.onboarding_not_enabled),
                            style = MaterialTheme.typography.titleSmall,
                        )
                    StepNote.NONE -> {}
                }
                if (launchFailed) {
                    Text(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        textAlign = TextAlign.Start,
                        text = stringResource(R.string.onboarding_settings_launch_failed),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when {
                    page == OnboardingPage.WELCOME ->
                        // The only explicit decline in the tour.
                        TextButton(onClick = { onSkip() }) {
                            Text(stringResource(R.string.onboarding_skip))
                        }
                    controls.showNotNow ->
                        TextButton(onClick = onNotNow) { Text(stringResource(R.string.onboarding_not_now)) }
                    else ->
                        TextButton(onClick = onBack) {
                            Text(stringResource(R.string.onboarding_back))
                        }
                }
                PageAction(page, controls = controls, isLast = isLast, advance = advance, onPromptAnswered = onPromptAnswered, onLaunchFailed = onLaunchFailed)
            }
        }
    }
}

/** The primary action of each step: plain navigation for usage steps and for permissions that are
 * already granted, otherwise the permission prompt or settings link. A settings screen that fails
 * to open does not advance silently: a generic settings fallback is tried, then [onLaunchFailed]
 * shows an inline message and the user stays on the step. */
@Composable
internal fun PageAction(
    page: OnboardingPage,
    controls: StepControls,
    isLast: Boolean,
    advance: () -> Unit,
    onPromptAnswered: () -> Unit,
    onLaunchFailed: () -> Unit,
) {
    val context = LocalContext.current
    fun fallbackSettings() {
        try {
            context.startActivity(Intent(Settings.ACTION_SETTINGS))
        } catch (e: ActivityNotFoundException) {
            onLaunchFailed()
        } catch (e: SecurityException) {
            onLaunchFailed()
        }
    }
    fun launchSettings(intent: Intent) {
        try {
            // Stay on this step: the lifecycle observer re-reads the OS state on return and
            // the step then offers Next (granted) or Not now / the button again (not granted).
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            fallbackSettings()
        } catch (e: SecurityException) {
            fallbackSettings()
        }
    }
    val pkg = Uri.parse("package:" + context.packageName)
    val plainLabel = if (isLast) R.string.onboarding_done else R.string.onboarding_next
    if (controls.primary == PrimaryAction.NEXT) {
        Button(onClick = advance) { Text(stringResource(plainLabel)) }
        return
    }
    when (page) {
        OnboardingPage.NOTIFICATIONS -> {
            val launcher =
                rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onPromptAnswered() }
            Button(onClick = { launcher.launch(android.Manifest.permission.POST_NOTIFICATIONS) }) {
                Text(stringResource(R.string.onboarding_allow_notifications))
            }
        }
        OnboardingPage.BATTERY -> {
            var directBatteryAsked by rememberSaveable { mutableStateOf(false) }
            Button(
                onClick = {
                    val list = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    val route =
                        batteryRouteFor(
                            declaresDirectRequest = declaresBatteryRequest(context),
                            alreadyAsked = directBatteryAsked,
                        )
                    if (route == BatteryRoute.DIRECT_REQUEST) {
                        // Asked once. On return the lifecycle observer re-reads the real OS state;
                        // if the app is still not exempt, the next press opens the battery list.
                        directBatteryAsked = true
                        try {
                            requestBatteryExemption(context, pkg)
                        } catch (e: ActivityNotFoundException) {
                            launchSettings(list)
                        } catch (e: SecurityException) {
                            launchSettings(list)
                        }
                    } else {
                        launchSettings(list)
                    }
                }
            ) {
                Text(stringResource(R.string.open_settings))
            }
        }
        OnboardingPage.FILE_ACCESS ->
            Button(
                onClick = {
                    launchSettings(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkg))
                }
            ) {
                Text(stringResource(R.string.onboarding_allow_files))
            }
        OnboardingPage.INSTALL_UPDATES ->
            Button(
                onClick = { launchSettings(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkg)) }
            ) {
                Text(stringResource(R.string.onboarding_allow_updates))
            }
        else -> Button(onClick = advance) { Text(stringResource(plainLabel)) }
    }
}
