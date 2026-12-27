import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

plugins {
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

extensions.configure<KotlinMultiplatformExtension> {
    jvm()
    iosArm64()
    iosSimulatorArm64()
}

dependencies {
    "commonMainApi"(project(":runtime"))
    "commonMainApi"(libs.jetbrains.navigation3.ui)
    "commonMainImplementation"(libs.jetbrains.lifecycle.viewmodel.navigation3)
    "commonMainImplementation"(libs.jetbrains.lifecycle.viewmodel.savedstate)
    "jvmMainCompileOnly"(libs.android.stubs)
    constraints {
        "jvmMainApi"(libs.navigation3.ui)
        "jvmMainImplementation"(libs.lifecycle.viewmodel.navigation3)
        "jvmMainImplementation"(libs.lifecycle.viewmodel.savedstate)
    }
}
