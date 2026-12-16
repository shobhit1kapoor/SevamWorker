import java.util.Properties
import java.net.URI
import java.util.Base64
import groovy.json.JsonSlurper
import org.gradle.api.DefaultTask
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.TaskAction

/*
 * Copyright 2020 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.google.services) apply false
}

if (project.file("google-services.json").isFile) {
    pluginManager.apply("com.google.gms.google-services")
}

fun String.asBuildConfigString(): String {
    val escaped = replace("\\", "\\\\").replace("\"", "\\\"")
    return "\"$escaped\""
}

fun org.gradle.api.Project.resolveLocalConfig(vararg keys: String, default: String = ""): String {
    val localProperties = Properties()
    val localPropertiesFile = rootProject.file("local.properties")
    if (localPropertiesFile.isFile) {
        localPropertiesFile.inputStream().use { input ->
            localProperties.load(input)
        }
    }
    for (key in keys) {
        providers.gradleProperty(key).orNull?.let { return it }
        providers.environmentVariable(key).orNull?.let { return it }
        val localValue = localProperties.getProperty(key)
        if (!localValue.isNullOrBlank()) return localValue
    }
    return default
}

val releaseStoreFile = project.resolveLocalConfig("SEVAM_RELEASE_STORE_FILE")
val releaseStorePassword = project.resolveLocalConfig("SEVAM_RELEASE_STORE_PASSWORD")
val releaseKeyAlias = project.resolveLocalConfig("SEVAM_RELEASE_KEY_ALIAS")
val releaseKeyPassword = project.resolveLocalConfig("SEVAM_RELEASE_KEY_PASSWORD")
val releaseSigningConfigured = releaseStoreFile.isNotBlank() &&
    releaseStorePassword.isNotBlank() &&
    releaseKeyAlias.isNotBlank() &&
    releaseKeyPassword.isNotBlank() &&
    rootProject.file(releaseStoreFile).isFile
val requireReleaseSigning = project.resolveLocalConfig("SEVAM_REQUIRE_RELEASE_SIGNING", default = "true")
    .equals("true", ignoreCase = true)

val releaseSupabaseUrl = project.resolveLocalConfig("SUPABASE_URL_RELEASE", "SUPABASE_URL", "NEXT_PUBLIC_SUPABASE_URL")
val releaseSupabaseKey = project.resolveLocalConfig("SUPABASE_ANON_KEY_RELEASE", "SUPABASE_ANON_KEY", "NEXT_PUBLIC_SUPABASE_ANON_KEY")
val releaseApiUrl = project.resolveLocalConfig("SEVAM_API_BASE_URL", "SEVAM_WEB_BASE_URL", "NEXT_PUBLIC_APP_URL")
val appVersionCode = project.resolveLocalConfig("SEVAM_VERSION_CODE", default = "1").toIntOrNull()
    ?.takeIf { it in 1..2_100_000_000 }
    ?: throw GradleException("SEVAM_VERSION_CODE must be between 1 and 2100000000.")
val appVersionName = project.resolveLocalConfig("SEVAM_VERSION_NAME", default = "1.0")
    .takeIf { it.matches(Regex("[A-Za-z0-9][A-Za-z0-9._+-]{0,49}")) }
    ?: throw GradleException("SEVAM_VERSION_NAME must be a valid short version string.")
abstract class VerifyReleaseBackend : DefaultTask() {
    @get:Input abstract val backendUrl: Property<String>
    @get:Input abstract val publicKeyValue: Property<String>
    @get:Input abstract val apiUrl: Property<String>
    @get:Input abstract val firebaseConfigured: Property<Boolean>

    @TaskAction fun verify() {
        if (!firebaseConfigured.get()) {
            throw GradleException("Release requires app/google-services.json for partner job notifications.")
        }
        if (apiUrl.get().isNotBlank()) {
            val api = runCatching { URI(apiUrl.get()) }.getOrNull()
            if (api?.scheme != "https" || api.host.isNullOrBlank() || api.userInfo != null ||
                api.query != null || api.fragment != null
            ) throw GradleException("Release requires a valid HTTPS custom API URL.")
        }
        val url = runCatching { URI(backendUrl.get()) }.getOrNull()
        if (url?.scheme != "https" || url.host.isNullOrBlank() || url.userInfo != null ||
            url.query != null || url.fragment != null || url.host == "localhost"
        ) {
            throw GradleException("Release requires a valid HTTPS Supabase URL.")
        }
        val key = publicKeyValue.get()
        val publicKey = if (key.startsWith("sb_publishable_")) {
            key.length > "sb_publishable_".length
        } else {
            runCatching {
                val parts = key.split('.')
                require(parts.size == 3)
                val payload = String(Base64.getUrlDecoder().decode(parts[1]), Charsets.UTF_8)
                val claims = JsonSlurper().parseText(payload) as Map<*, *>
                claims["role"] == "anon" && claims["ref"] == url.host.substringBefore('.')
            }.getOrDefault(false)
        }
        if (!publicKey) {
            throw GradleException("Release requires a matching Supabase anon or publishable key, never a service-role key.")
        }
    }
}
val verifyReleaseBackend = tasks.register<VerifyReleaseBackend>("verifyReleaseBackend") {
    backendUrl.set(releaseSupabaseUrl)
    publicKeyValue.set(releaseSupabaseKey)
    apiUrl.set(releaseApiUrl)
    firebaseConfigured.set(project.file("google-services.json").isFile)
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(verifyReleaseBackend) }

if (requireReleaseSigning && !releaseSigningConfigured) {
    val signingGuard = tasks.register("verifyReleaseSigning") {
        doLast {
            throw GradleException("Release signing is required, but the keystore settings are missing or invalid.")
        }
    }
    tasks.matching { it.name in setOf("packageRelease", "assembleRelease", "bundleRelease") }
        .configureEach { dependsOn(signingGuard) }
}

android {
    namespace = "com.sevam.partner"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.sevam.partner"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = appVersionCode
        versionName = appVersionName
        buildConfigField(
            "String",
            "SUPABASE_URL",
            project.resolveLocalConfig("SUPABASE_URL", "NEXT_PUBLIC_SUPABASE_URL", default = "").asBuildConfigString(),
        )
        buildConfigField(
            "String",
            "SUPABASE_ANON_KEY",
            project.resolveLocalConfig("SUPABASE_ANON_KEY", "NEXT_PUBLIC_SUPABASE_ANON_KEY", default = "").asBuildConfigString(),
        )
        buildConfigField(
            "String",
            "SEVAM_API_BASE_URL",
            project.resolveLocalConfig("SEVAM_API_BASE_URL", "SEVAM_WEB_BASE_URL", "NEXT_PUBLIC_APP_URL", default = "").asBuildConfigString(),
        )

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        javaCompileOptions {
            annotationProcessorOptions {
                arguments += "room.incremental" to "true"
            }
        }
    }

    signingConfigs {
        if (releaseSigningConfigured) {
            create("configuredRelease") {
                storeFile = rootProject.file(releaseStoreFile)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        getByName("debug") {
            isMinifyEnabled = false
            isTestCoverageEnabled = false
            buildConfigField(
                "String",
                "SUPABASE_URL",
                project.resolveLocalConfig("SUPABASE_URL_DEBUG", "SUPABASE_URL", "NEXT_PUBLIC_SUPABASE_URL", default = "").asBuildConfigString(),
            )
            buildConfigField(
                "String",
                "SUPABASE_ANON_KEY",
                project.resolveLocalConfig("SUPABASE_ANON_KEY_DEBUG", "SUPABASE_ANON_KEY", "NEXT_PUBLIC_SUPABASE_ANON_KEY", default = "").asBuildConfigString(),
            )
            proguardFiles(getDefaultProguardFile("proguard-android.txt"), "proguard-rules.pro")
            testProguardFiles(getDefaultProguardFile("proguard-android.txt"), "proguardTest-rules.pro")
        }

        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            if (releaseSigningConfigured) {
                signingConfig = signingConfigs.getByName("configuredRelease")
            }
            buildConfigField(
                "String",
                "SUPABASE_URL",
                releaseSupabaseUrl.asBuildConfigString(),
            )
            buildConfigField(
                "String",
                "SUPABASE_ANON_KEY",
                releaseSupabaseKey.asBuildConfigString(),
            )
            proguardFiles(getDefaultProguardFile("proguard-android.txt"), "proguard-rules.pro")
            testProguardFiles(getDefaultProguardFile("proguard-android.txt"), "proguardTest-rules.pro")
        }
    }

    // Always show the result of every unit test, even if it passes.
    testOptions.unitTests {
        isIncludeAndroidResources = true

        all { test ->
            with(test) {
                testLogging {
                    events = setOf(
                        org.gradle.api.tasks.testing.logging.TestLogEvent.PASSED,
                        org.gradle.api.tasks.testing.logging.TestLogEvent.SKIPPED,
                        org.gradle.api.tasks.testing.logging.TestLogEvent.FAILED,
                        org.gradle.api.tasks.testing.logging.TestLogEvent.STANDARD_OUT,
                        org.gradle.api.tasks.testing.logging.TestLogEvent.STANDARD_ERROR,
                    )
                }
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        excludes += "META-INF/AL2.0"
        excludes += "META-INF/LGPL2.1"
    }

    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
        kotlinOptions {
            freeCompilerArgs += "-opt-in=kotlin.RequiresOptIn"
        }
    }
}

/*
 Dependency versions are defined in the top level build.gradle file. This helps keeping track of
 all versions in a single place. This improves readability and helps managing project complexity.
 */
dependencies {

    // Sevam Partner modules
    implementation(project(":core:ui"))

    // App dependencies
    implementation(libs.androidx.annotation)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.work.ktx)
    implementation(libs.androidx.security.crypto)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.timber)
    implementation(libs.androidx.test.espresso.idling.resources)
    implementation(libs.firebase.messaging)

    // Architecture Components
    implementation(libs.androidx.lifecycle.runtimeCompose)
    implementation(libs.androidx.lifecycle.viewModelCompose)
    implementation(libs.kotlinx.serialization.json)

    // Hilt
    implementation(libs.hilt.android.core)
    implementation(libs.androidx.hilt.navigation.compose)
    ksp(libs.hilt.compiler)

    // Jetpack Compose
    val composeBom = platform(libs.androidx.compose.bom)

    implementation(libs.androidx.activity.compose)
    implementation(composeBom)
    implementation(libs.androidx.compose.foundation.core)
    implementation(libs.androidx.compose.foundation.layout)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.iconsExtended)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtimeCompose)
    implementation(libs.androidx.lifecycle.viewModelCompose)
    implementation(libs.accompanist.appcompat.theme)
    implementation(libs.accompanist.swiperefresh)

    debugImplementation(composeBom)
    debugImplementation(libs.androidx.compose.ui.tooling.core)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    // Dependencies for local unit tests
    testImplementation(composeBom)
    testImplementation(libs.junit4)
    testImplementation(libs.androidx.archcore.testing)
    testImplementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.navigation.testing)
    testImplementation(libs.androidx.test.espresso.core)
    testImplementation(libs.androidx.test.espresso.contrib)
    testImplementation(libs.androidx.test.espresso.intents)
    testImplementation(libs.google.truth)
    testImplementation(libs.androidx.compose.ui.test.junit)
    testImplementation(libs.org.json)

    // JVM tests - Hilt
    testImplementation(libs.hilt.android.testing)
    kspTest(libs.hilt.compiler)

    // Dependencies for Android unit tests
    androidTestImplementation(composeBom)
    androidTestImplementation(libs.junit4)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.compose.ui.test.junit)

    // AndroidX Test - JVM testing
    testImplementation(libs.androidx.test.core.ktx)
    testImplementation(libs.androidx.test.ext)
    testImplementation(libs.androidx.test.rules)
    // AndroidX Test - Instrumented testing
    androidTestImplementation(libs.androidx.test.core.ktx)
    androidTestImplementation(libs.androidx.test.ext)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.room.testing)
    androidTestImplementation(libs.androidx.archcore.testing)
    androidTestImplementation(libs.androidx.navigation.testing)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.androidx.test.espresso.contrib)
    androidTestImplementation(libs.androidx.test.espresso.intents)
    androidTestImplementation(libs.androidx.test.espresso.idling.resources)
    androidTestImplementation(libs.androidx.test.espresso.idling.concurrent)
    // AndroidX Test - Hilt testing
    androidTestImplementation(libs.hilt.android.testing)
    kspAndroidTest(libs.hilt.compiler)
}
