import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.library")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The 200 campaign levels live in campaign/levels.tsv; this turns them into Kotlin so every
// platform reads them the same way, without a platform resource API.
val generateCampaign by tasks.registering {
    val source = layout.projectDirectory.file("campaign/levels.tsv")
    val output = layout.buildDirectory.dir("generated/campaign/kotlin")
    inputs.file(source)
    outputs.dir(output)
    doLast {
        val rows = source.asFile.readLines(Charsets.UTF_8).joinToString(",\n") { line ->
            "    \"" + line.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\$").replace("\t", "\t") + "\""
        }
        val file = output.get().file("com/hexdominion/game/core/campaign/CampaignData.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            "package com.hexdominion.game.core.campaign\n\n" +
                "// Generated from shared/campaign/levels.tsv. Edit that file instead.\n" +
                "internal val campaignRows: List<String> = listOf(\n$rows\n)\n"
        )
    }
}

kotlin {
    androidTarget {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    // Desktop JVM: only for rendering screen previews on a PC (./gradlew :shared:desktopTest).
    jvm("desktop")
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(generateCampaign)
            dependencies {
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation(compose.ui)
                implementation("org.jetbrains.compose.ui:ui-backhandler:1.8.2")
                implementation("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel:2.9.0")
                implementation("org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
                implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.6.2")
            }
        }
        androidUnitTest.dependencies {
            implementation("junit:junit:4.13.2")
        }
        val desktopTest by getting {
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
                implementation("junit:junit:4.13.2")
            }
        }
    }
}

android {
    namespace = "com.hexdominion.game.shared"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
