@file:Suppress("UnstableApiUsage")

import com.android.build.api.variant.FilterConfiguration
import java.io.FileInputStream
import java.util.Properties
import org.gradle.api.GradleException

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.room)
    alias(libs.plugins.ktfmt.gradle)
}

val keystorePropertiesFile: File = rootProject.file("keystore.properties")
val keystoreProperties: Properties = Properties()
if (keystorePropertiesFile.exists()) {
    FileInputStream(keystorePropertiesFile).use { input ->
        keystoreProperties.load(input)
    }
}

fun signingValue(environmentName: String, propertyName: String): String? =
    System.getenv(environmentName)?.takeIf { it.isNotBlank() }
        ?: keystoreProperties.getProperty(propertyName)?.takeIf { it.isNotBlank() }

val uploadKeyAlias = signingValue("SEALI_UPLOAD_KEY_ALIAS", "keyAlias")
val uploadKeyPassword = signingValue("SEALI_UPLOAD_KEY_PASSWORD", "keyPassword")
val uploadStorePassword = signingValue("SEALI_UPLOAD_STORE_PASSWORD", "storePassword")
val uploadStoreFilePath = signingValue("SEALI_UPLOAD_KEYSTORE_FILE", "storeFile")
val uploadStoreType = signingValue("SEALI_UPLOAD_KEYSTORE_TYPE", "storeType") ?: "JKS"
val signingValues = listOf(uploadKeyAlias, uploadKeyPassword, uploadStorePassword, uploadStoreFilePath)
val hasAnySigningValue = signingValues.any { !it.isNullOrBlank() }
val signingConfigured = signingValues.all { !it.isNullOrBlank() }
val uploadKeystoreFile = uploadStoreFilePath?.let { rootProject.file(it) }

if (hasAnySigningValue && !signingConfigured) {
    throw GradleException(
        "Seali upload signing configuration is incomplete. Provide the alias, key password, store password, and keystore file."
    )
}

// Play variant (com.frpboy.seali.google) signing is fully separate from the
// GitHub upload key above (owner decision 2026-11-15: separate package,
// separate keys, no cross-updates). The two keystores never substitute for
// each other; a channel without its own complete configuration fails closed
// in the release task guards below.
val playUploadKeyAlias = signingValue("SEALI_PLAY_UPLOAD_KEY_ALIAS", "playKeyAlias")
val playUploadKeyPassword = signingValue("SEALI_PLAY_UPLOAD_KEY_PASSWORD", "playKeyPassword")
val playUploadStorePassword = signingValue("SEALI_PLAY_UPLOAD_STORE_PASSWORD", "playStorePassword")
val playUploadStoreFilePath = signingValue("SEALI_PLAY_UPLOAD_KEYSTORE_FILE", "playStoreFile")
val playUploadStoreType = signingValue("SEALI_PLAY_UPLOAD_KEYSTORE_TYPE", "playStoreType") ?: "JKS"
val playSigningValues =
    listOf(playUploadKeyAlias, playUploadKeyPassword, playUploadStorePassword, playUploadStoreFilePath)
val hasAnyPlaySigningValue = playSigningValues.any { !it.isNullOrBlank() }
val playSigningConfigured = playSigningValues.all { !it.isNullOrBlank() }
val playUploadKeystoreFile = playUploadStoreFilePath?.let { rootProject.file(it) }

if (hasAnyPlaySigningValue && !playSigningConfigured) {
    throw GradleException(
        "Seali Play upload signing configuration is incomplete. Provide the Play alias, key password, store password, and keystore file."
    )
}

// Crash reporting: the owner's Sentry project is
// K4NN4N/seali (Android). Its DSN is a public client key, not a secret. It is
// wired ONLY into the GitHub-channel flavors (generic, githubPreview) in
// productFlavors below. The defaultConfig value stays blank, fdroid inherits
// the blank (it ships a no-op CrashReporting with no Sentry SDK), and the
// play flavor hard-overrides to blank: the Play build must never report,
// because the Play Data Safety declaration states no data is collected and
// scripts/release-qualification/qualify_play_aab.py requires Sentry to stay
// disabled in the Play bundle. -PSEALI_SENTRY_DSN overrides the
// GitHub-channel value only; it can never reach the Play flavor.
val sealiSentryDsn: String =
    providers.gradleProperty("SEALI_SENTRY_DSN")
        .orElse(
            "https://c909c219e99084d3bef23f015fd344db@o4510460282601472.ingest.us.sentry.io/4512436382597120"
        )
        .get()

// Alpha7 ships only the reviewed source-built ARM64 payload set. Source compilation
// and unit tests are payload-free; APK packaging verifies staged input custody.
val splitApks = project.hasProperty("splitApks")

val abiFilterList = (properties["ABI_FILTERS"] as String).split(';')

val abiCodes = mapOf("armeabi-v7a" to 1, "arm64-v8a" to 2, "x86" to 3, "x86_64" to 4)

val baseVersionName = currentVersion.name
val currentVersionCode = currentVersion.code.toInt()

val verifyAlpha7Inputs = tasks.register<Exec>("verifyAlpha7BuildInputs") {
    workingDir(rootProject.projectDir)
    // Native payloads are intentionally untracked. Always rehash before packaging.
    outputs.upToDateWhen { false }
}
gradle.projectsEvaluated {
    val nativeRoots = rootProject.allprojects.flatMap { owner ->
        owner.extensions.findByType(com.android.build.gradle.BaseExtension::class.java)
            ?.sourceSets?.flatMap { it.jniLibs.srcDirs } ?: emptyList()
    }.distinct().sortedBy { it.absolutePath }
    val args = nativeRoots.flatMap { listOf("--native-root", it.absolutePath) }
    val command = listOf("python3", "scripts/build-contract/verify-alpha7-inputs.py", "--root", rootProject.projectDir.absolutePath) + args
    verifyAlpha7Inputs.configure { commandLine(command) }
}
tasks.configureEach {
    if ((name.startsWith("merge") && (name.endsWith("NativeLibs") || name.endsWith("JniLibFolders") || name.endsWith("Assets"))) ||
        (name.startsWith("compress") && name.endsWith("Assets"))) {
        dependsOn(verifyAlpha7Inputs)
        val supportedAlpha7Abi = !splitApks && abiFilterList == listOf("arm64-v8a")
        doFirst {
            check(supportedAlpha7Abi) {
                "Alpha7 packaging supports the reviewed ARM64 payload set only; split/other ABI builds are not qualified."
            }
        }
    }
}

android {
    compileSdk = 36

    if (signingConfigured) {
        signingConfigs {
            create("githubPublish") {
                keyAlias = uploadKeyAlias!!
                keyPassword = uploadKeyPassword!!
                storeFile = uploadKeystoreFile!!
                storePassword = uploadStorePassword!!
                storeType = uploadStoreType
            }
        }
    }

    if (playSigningConfigured) {
        signingConfigs {
            create("playPublish") {
                keyAlias = playUploadKeyAlias!!
                keyPassword = playUploadKeyPassword!!
                storeFile = playUploadKeystoreFile!!
                storePassword = playUploadStorePassword!!
                storeType = playUploadStoreType
            }
        }
    }

    buildFeatures { buildConfig = true }

    // Only the render workflow (-PsealiRenderTests) merges resources into unit tests, so every other
    // unit run keeps its current setup. The render test skips itself without SEALI_RENDER.
    testOptions {
        unitTests { isIncludeAndroidResources = providers.gradleProperty("sealiRenderTests").isPresent }
    }

    defaultConfig {
        // Blank by default; the GitHub-channel flavors opt in to the owner's
        // Sentry DSN (see sealiSentryDsn above). Empty disables reporting in
        // CrashReporting.init.
        buildConfigField("String", "SEALI_SENTRY_DSN", "\"\"")
        buildConfigField("String", "SEALI_STORAGE_FOLDER", "\"Seali\"")
        // Debug builds (CI, the Seali Test identity, local) never report unless
        // built with -PSEALI_SENTRY_TEST_RECEIPT=true, and then only into the
        // "test" environment (see CrashReporting.reportingAllowed).
        buildConfigField(
            "boolean",
            "SEALI_SENTRY_TEST_RECEIPT",
            (providers.gradleProperty("SEALI_SENTRY_TEST_RECEIPT").orNull == "true").toString(),
        )
        applicationId = "com.frpboy.seali"
        minSdk = 26
        targetSdk = 36
        versionCode = 200_010_400
        check(versionCode == currentVersionCode)

        versionName = baseVersionName
        testInstrumentationRunner = "com.frpboy.seali.SealiTestRunner"
        vectorDrawables { useSupportLibrary = true }

        if (splitApks) {
            splits {
                abi {
                    isEnable = true
                    reset()
                    include("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
                    isUniversalApk = true
                }
            }
        } else {
            ndk { abiFilters.addAll(abiFilterList) }
        }
    }

    room { schemaDirectory("$projectDir/schemas") }
    ksp { arg("room.incremental", "true") }

    androidComponents {
        onVariants { variant ->
            variant.outputs.forEach { output ->
                val name =
                    if (splitApks) {
                        output.filters
                            .find { it.filterType == FilterConfiguration.FilterType.ABI }
                            ?.identifier
                    } else {
                        abiFilterList.firstOrNull()
                    }

                val baseAbiCode = abiCodes[name]

                // Private test identity only (debug + -PsealiTestIdentity=true): a higher code so a
                // rebuilt test APK updates the installed one. Production, SBS and Play keep their values.
                val testBump =
                    if (
                        providers.gradleProperty("sealiTestIdentity").orNull == "true" &&
                            variant.buildType == "debug"
                    ) {
                        10
                    } else {
                        0
                    }

                if (baseAbiCode != null) {
                    output.versionCode.set(baseAbiCode + (output.versionCode.get() ?: 0) + testBump)
                } else if (testBump > 0) {
                    output.versionCode.set((output.versionCode.get() ?: 0) + testBump)
                }
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            resValue("string", "app_name", "Seali Debug")
            // Opt-in side-by-side identity for private handoff builds: only when
            // -PsealiSideBySide=true is passed. Default builds are unchanged.
            if (providers.gradleProperty("sealiSideBySide").orNull == "true") {
                applicationIdSuffix = ".debug.sbs"
                resValue("string", "app_name", "Seali Debug SBS")
            }
            // Persistent test-only identity (own applicationId, own signer). Only when
            // -PsealiTestIdentity=true; never used for release or Play. The build never sees the key:
            // the APK is re-signed afterwards by a separate step.
            if (providers.gradleProperty("sealiTestIdentity").orNull == "true") {
                applicationIdSuffix = ".debug.test"
                resValue("string", "app_name", "Seali Test")
                // Own download/temp/private folders so this identity never shares Download/Seali.
                buildConfigField("String", "SEALI_STORAGE_FOLDER", "\"Seali-Test\"")
            }
        }
    }

    flavorDimensions += "publishChannel"

    productFlavors {
        create("generic") {
            dimension = "publishChannel"
            isDefault = true
            buildConfigField("String", "SEALI_SENTRY_DSN", "\"$sealiSentryDsn\"")
            if (signingConfigured) {
                signingConfig = signingConfigs.getByName("githubPublish")
            }
        }

        create("githubPreview") {
            dimension = "publishChannel"
            applicationIdSuffix = ".preview"
            buildConfigField("String", "SEALI_SENTRY_DSN", "\"$sealiSentryDsn\"")
            resValue("string", "app_name", "Seali Preview")
            if (signingConfigured) {
                signingConfig = signingConfigs.getByName("githubPublish")
            }
        }

        create("fdroid") {
            dimension = "publishChannel"
            versionName = "$baseVersionName-(F-Droid)"
            if (signingConfigured) {
                signingConfig = signingConfigs.getByName("githubPublish")
            }
        }

        create("play") {
            dimension = "publishChannel"
            // Google Play build: separate package so the Play and GitHub
            // variants coexist and never update each other. No sideload
            // updater, no runtime yt-dlp downloads, no all-files-access
            // permission. Signed only with the dedicated Play upload key;
            // the GitHub release key is never applied to this flavor.
            applicationId = "com.frpboy.seali.google"
            // Play never reports: blank DSN, hard-overridden here so no
            // gradle property or CI env can enable Sentry in this flavor.
            buildConfigField("String", "SEALI_SENTRY_DSN", "\"\"")
            if (playSigningConfigured) {
                signingConfig = signingConfigs.getByName("playPublish")
            }
        }
    }

    // Real CrashReporting (Sentry) sources and their unit tests, for every
    // flavor except fdroid, which has its own no-op in src/fdroid.
    for (flavor in listOf("generic", "githubPreview", "play")) {
        sourceSets.maybeCreate(flavor).java.srcDir("src/sentry/java")
        sourceSets.maybeCreate("test${flavor.replaceFirstChar { it.uppercase() }}")
            .java.srcDir("src/sentryTest/java")
    }

    // Source boundary: only the Play flavor restricts sources (src/play); the others
    // share an unrestricted no-op policy.
    for (flavor in listOf("generic", "githubPreview", "fdroid")) {
        sourceSets.maybeCreate(flavor).java.srcDir("src/unrestricted/java")
    }


    lint { disable.addAll(listOf("MissingTranslation", "ExtraTranslation", "MissingQuantity")) }

    applicationVariants.all {
        outputs.all {
            (this as com.android.build.gradle.internal.api.BaseVariantOutputImpl).outputFileName =
                "Seali-${defaultConfig.versionName}-${name}.apk"
        }
    }

    kotlinOptions { freeCompilerArgs = freeCompilerArgs + "-opt-in=kotlin.RequiresOptIn" }

    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
        jniLibs.useLegacyPackaging = true
        jniLibs.keepDebugSymbols += "**/*.so" // Do not mutate independently reviewed payload bytes.
    }
    androidResources { generateLocaleConfig = true }

    namespace = "com.frpboy.seali"
}

tasks.configureEach {
    val isGenericReleaseTask =
        name in setOf("packageGenericRelease", "signGenericReleaseBundle", "bundleGenericRelease")
    val isPlayReleaseTask =
        name in setOf("packagePlayRelease", "signPlayReleaseBundle", "bundlePlayRelease")
    if (isGenericReleaseTask || isPlayReleaseTask) {
        // Capture the signing preconditions as lambda-local values. A task
        // action that references build-script members captures the Gradle
        // script object, which the configuration cache cannot serialize.
        val channelName = if (isPlayReleaseTask) "Play" else "Generic"
        val releaseSigningConfigured =
            if (isPlayReleaseTask) playSigningConfigured else signingConfigured
        val releaseKeystorePresent =
            if (isPlayReleaseTask) playUploadKeystoreFile?.isFile == true
            else uploadKeystoreFile?.isFile == true
        doFirst {
            if (!releaseSigningConfigured || !releaseKeystorePresent) {
                throw GradleException(
                    "$channelName release artifacts must be signed with the dedicated $channelName upload key. Configure a valid Seali $channelName upload keystore before building."
                )
            }
        }
    }
}

ktfmt { kotlinLangStyle() }

kotlin { jvmToolchain(21) }

dependencies {
    implementation(project(":color"))

    implementation(libs.bundles.core)

    implementation(libs.androidx.lifecycle.runtimeCompose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.bundles.androidxCompose)
    implementation(libs.bundles.accompanist)

    implementation(libs.coil.kt.compose)
    // Crash reporting is compiled only into the non-F-Droid flavors; the
    // fdroid flavor ships a no-op CrashReporting and no Sentry classes.
    "genericImplementation"(libs.sentry.android.core)
    "githubPreviewImplementation"(libs.sentry.android.core)
    "playImplementation"(libs.sentry.android.core)

    implementation(libs.kotlinx.serialization.json)

    implementation(libs.koin.android)
    implementation(libs.koin.compose)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(libs.okhttp)

    implementation("io.github.frpboy.youtubedl-android:library:0.1.0-alpha.8")
    implementation("io.github.frpboy.youtubedl-android:ffmpeg:0.1.0-alpha.8")
    implementation("io.github.frpboy.youtubedl-android:common:0.1.0-alpha.8")
    implementation("com.fasterxml.jackson.core:jackson-databind:2.21.9")
    implementation("com.fasterxml.jackson.core:jackson-annotations:2.21")
    implementation("commons-io:commons-io:2.22.0")
    implementation("org.apache.commons:commons-compress:1.28.0")

    implementation(project(":frpboy-mmkv"))

    testImplementation(libs.junit4)
    // Render-only harness (JVM, no device): real composables drawn with Robolectric native graphics.
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test)
    testImplementation("org.robolectric:robolectric:4.14.1")
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test)
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation(libs.androidx.test.ext)
    androidTestImplementation(libs.androidx.test.espresso.core)
    implementation(libs.androidx.compose.ui.tooling)
}

// Local isolated Maven qualification. Actual per-variant selected AAR bytes gate packaging.
androidComponents {
    onVariants { variant ->
        val upperName = variant.name.replaceFirstChar { it.uppercaseChar() }
        val ownedAars = configurations.getByName("${variant.name}RuntimeClasspath").incoming.artifactView {
            componentFilter {
                it is org.gradle.api.artifacts.component.ModuleComponentIdentifier &&
                    it.group == "io.github.frpboy.youtubedl-android"
            }
            attributes {
                attribute(org.gradle.api.artifacts.type.ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, "aar")
            }
        }.files
        val verifyOwned = tasks.register<VerifyAlpha7MavenTask>("verify${upperName}ReviewedMaven") {
            selectedAars.from(ownedAars)
            artifactLock.set(rootProject.layout.projectDirectory.file("scripts/build-contract/alpha8-maven-lock.json"))
            verifierScript.set(rootProject.layout.projectDirectory.file("scripts/build-contract/verify-alpha7-maven.py"))
            repositoryRoot.set(rootProject.layout.projectDirectory)
        }
        tasks.configureEach {
            if ((name.startsWith("merge${upperName}") &&
                    (name.endsWith("Assets") || name.endsWith("NativeLibs") || name.endsWith("JniLibFolders"))) ||
                name == "compress${upperName}Assets") {
                dependsOn(verifyOwned)
            }
        }
    }
}

// The JVM render test (Robolectric) runs only in the render lane (-PsealiRenderTests). Excluding it
// at the task level keeps it from being loaded at all in every normal unit run (generic, play, fdroid).
tasks.withType<Test>().configureEach {
    if (!providers.gradleProperty("sealiRenderTests").isPresent) {
        filter.excludeTestsMatching("com.frpboy.seali.ui.page.onboarding.OnboardingRenderTest")
    }
}
