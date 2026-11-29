import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.UnresolvedDependencyResult
import java.net.URI

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.google.devtools.ksp)
    alias(libs.plugins.hilt)
    id("com.android.compose.screenshot") version "0.0.1-alpha16"
}

android {
    experimentalProperties["android.experimental.enableScreenshotTest"] = true
    val gitCommitCount = providers.exec {
        commandLine("git", "rev-list", "--count", "HEAD")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim().toIntOrNull() ?: 1

    // CI-only instrumentation target; default builds retain debug instrumentation.
    testBuildType = if (providers.gradleProperty("apexfit.releaseSmoke").orNull == "true") "release" else "debug"

    namespace = "com.apexfit.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.apexfit.app"
        // The separate white-box test APK runs on API 35. Avoid the java.time L8
        // backport linkage boundary in that diagnostic variant only. The exact
        // production APK is built and launched separately with minSdk 24.
        minSdk = if (providers.gradleProperty("apexfit.releaseSmoke").orNull == "true") 26 else 24
        targetSdk = 36
        versionCode = gitCommitCount
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        val privacyUrl = System.getenv("PRIVACY_POLICY_URL") ?: "https://apexfit.app/privacy"
        val termsUrl   = System.getenv("TERMS_URL")          ?: "https://apexfit.app/terms"
        buildConfigField("String", "PRIVACY_POLICY_URL", "\"$privacyUrl\"")
        buildConfigField("String", "TERMS_URL",           "\"$termsUrl\"")
    }

    val keystorePath = System.getenv("KEYSTORE_PATH")
    val releaseRequested = gradle.startParameter.taskNames.any {
        it.contains("release", ignoreCase = true) || it.substringAfterLast(':') in listOf("build", "assemble", "bundle")
    }

    if (releaseRequested) {
        require(!keystorePath.isNullOrBlank() && rootProject.file(keystorePath).isFile &&
            !System.getenv("STORE_PASSWORD").isNullOrBlank() && !System.getenv("KEY_PASSWORD").isNullOrBlank()) {
            "Release builds require a valid upload keystore and signing credentials."
        }
        for (key in listOf("PRIVACY_POLICY_URL", "TERMS_URL")) {
            val url = System.getenv(key)?.let { runCatching { URI(it) }.getOrNull() }
            require(url?.scheme == "https" && !url.host.isNullOrBlank() && url.userInfo == null &&
                url.toString().none { it == '"' || it == '\\' || it.isISOControl() }) {
                "Release builds require an explicitly configured HTTPS $key."
            }
        }
    }

    signingConfigs {
        getByName("debug") {
            providers.gradleProperty("apexfit.debugKeystore").orNull?.let {
                storeFile = file(it)
            }
        }
        if (!keystorePath.isNullOrBlank()) {
            create("release") {
                storeFile = rootProject.file(keystorePath)
                storePassword = System.getenv("STORE_PASSWORD")
                keyAlias = "upload"
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isCrunchPngs = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // White-box instrumentation links to APIs otherwise removed from the target APK.
            // Never apply this extra ABI to an ordinary production release.
            if (providers.gradleProperty("apexfit.releaseSmoke").orNull == "true") {
                proguardFiles("proguard-release-smoke-target.pro")
            }
            testProguardFiles("proguard-android-test.pro")
            // Never silently sign a production release with the debug certificate.
            signingConfig = if (!keystorePath.isNullOrBlank()) signingConfigs.getByName("release") else null
        }
        debug {
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                // Robolectric fetches Android framework jars at test runtime,
                // outside Gradle's normal dependency cache. Use Google's Maven
                // Central mirror to avoid throttling on the direct Central URL.
                it.systemProperty(
                    "robolectric.dependency.repo.url",
                    "https://maven-central.storage-download.googleapis.com/maven2/"
                )
                it.systemProperty("robolectric.dependency.repo.id", "MavenCentralGoogleMirror")
            }
        }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
        warningsAsErrors = false
    }

    sourceSets {
        getByName("main").assets.directories.add("$projectDir/schemas")
        getByName("test").assets.directories.add("$projectDir/schemas")
        getByName("test").resources.directories.add("$projectDir/schemas")
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    "screenshotTestImplementation"(platform(libs.androidx.compose.bom))
    "screenshotTestImplementation"(libs.androidx.compose.ui.tooling)
    "screenshotTestImplementation"("com.android.tools.screenshot:screenshot-validation-api:0.0.1-alpha16")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.collections.immutable)
    implementation(libs.gson)
    implementation("io.coil-kt:coil-compose:2.7.0")

    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.core)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.room.testing)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.runner)

    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    "ksp"(libs.androidx.room.compiler)

    implementation("com.google.dagger:hilt-android:2.59.2")
    ksp("com.google.dagger:hilt-compiler:2.59.2")
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")
    implementation("androidx.hilt:hilt-work:1.2.0")
    ksp("androidx.hilt:hilt-compiler:1.2.0")
}


// Inventory the resolved runtime graph, not just declared catalog versions.
tasks.register("inventoryRuntimeDependencies") {
    val output = layout.buildDirectory.file("reports/security/runtime-dependencies.tsv")
    outputs.file(output)
    outputs.upToDateWhen { false }
    notCompatibleWithConfigurationCache("Resolves the current dependency graph")
    doLast {
        val lines = sortedSetOf<String>()
        for (variant in listOf("debugRuntimeClasspath", "releaseRuntimeClasspath")) {
            val result = configurations.getByName(variant).incoming.resolutionResult
            check(result.allDependencies.none { it is UnresolvedDependencyResult }) {
                "Unresolved dependencies in $variant"
            }
            result.allComponents.mapNotNull {
                it.id as? ModuleComponentIdentifier
            }.forEach { id -> lines += "$variant\t${id.group}:${id.module}\t${id.version}" }
        }
        check(lines.isNotEmpty()) { "Runtime inventory is empty" }
        output.get().asFile.apply {
            parentFile.mkdirs()
            writeText(lines.joinToString("\n", postfix = "\n"))
        }
    }
}
