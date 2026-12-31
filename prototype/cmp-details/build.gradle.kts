plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.ioc.di")
}

kotlin {
    jvmToolchain(21)

    android {
        namespace = "com.example.cmp.details"
        compileSdk {
            version = release(37) {
                minorApiLevel = 1
            }
        }
        minSdk = 24
    }
    jvm()
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            api("com.ioc:runtime-navigation:2.0")
            api(libs.jetbrains.compose.foundation)
            api(libs.jetbrains.lifecycle.viewmodel.savedstate)
        }
    }
}
