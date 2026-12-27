import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

plugins {
    alias(libs.plugins.kotlin.compose)
}

extensions.configure<KotlinMultiplatformExtension> {
    jvm()
    iosArm64()
    iosSimulatorArm64()
    applyDefaultHierarchyTemplate()
    sourceSets.getByName("nativeMain") {
        kotlin.srcDir("../runtime/src/viewModel/kotlin")
        dependencies {
            implementation(libs.native.lifecycle.viewmodel.savedstate)
        }
    }
}

dependencies {
    "commonMainImplementation"(project(":runtime"))
    "commonMainImplementation"(libs.jetbrains.compose.runtime)
    "commonMainImplementation"(libs.jetbrains.compose.ui)
    "commonMainImplementation"(libs.jetbrains.lifecycle.viewmodel.compose)
    constraints {
        "jvmMainImplementation"(libs.min.compose.runtime)
        "jvmMainImplementation"(libs.min.compose.ui)
        "jvmMainImplementation"(libs.min.lifecycle.viewmodel.compose)
    }
}
