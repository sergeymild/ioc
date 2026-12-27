plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("com.ioc.di")
}

kotlin {
    jvmToolchain(21)

    android {
        namespace = "com.example.kmp.data"
        compileSdk = 37
        minSdk = 24
    }
    jvm()
    iosArm64()
    iosSimulatorArm64()
}
