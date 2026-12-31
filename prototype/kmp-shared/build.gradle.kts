import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest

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
        namespace = "com.example.kmp.shared"
        compileSdk {
            version = release(37) {
                minorApiLevel = 1
            }
        }
        minSdk = 24
        withHostTest {}
    }
    jvm()
    listOf(iosArm64(), iosSimulatorArm64()).forEach {
        it.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":kmp-data"))
            implementation(project(":cmp-details"))
            implementation("com.ioc:runtime-navigation:0.3")
            implementation(libs.jetbrains.compose.foundation)
            implementation(libs.jetbrains.lifecycle.viewmodel.savedstate)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        jvmTest {
            kotlin.srcDir("src/uiTest/kotlin")
            dependencies {
                implementation(libs.jetbrains.compose.ui.test)
                implementation(compose.desktop.currentOs)
            }
        }
        iosTest {
            kotlin.srcDir("src/uiTest/kotlin")
            dependencies {
                implementation(libs.jetbrains.compose.ui.test)
            }
        }
    }
}

tasks.withType<Test>().configureEach {
    systemProperty("java.awt.headless", "true")
}

tasks.withType<KotlinNativeSimulatorTest>().configureEach {
    standalone.set(false)
    device.set(providers.gradleProperty("iosDevice"))
}
