plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.hexdominion.game"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.hexdominion.game"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "com.hexdominion.game.qa.VisualSmoke"
    }

    buildFeatures { compose = true }
    buildTypes {
        create("profile") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":shared"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    constraints {
        add("androidTestImplementation", "androidx.core:core:1.13.1")
        add("androidTestImplementation", "androidx.core:core-ktx:1.13.1")
        add("androidTestImplementation", "androidx.collection:collection-jvm:1.4.2")
        add("androidTestImplementation", "androidx.annotation:annotation-jvm:1.8.1")
    }
}
