import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

val android by configurations.creating

extensions.configure<KotlinMultiplatformExtension> {
    jvm()
    iosArm64()
    iosSimulatorArm64()
    sourceSets.getByName("jvmMain").kotlin.srcDir("src/viewModel/kotlin")
}

dependencies {
    android("androidx.lifecycle:lifecycle-viewmodel-android:${libs.versions.minLifecycle.get()}@aar")
    android("androidx.recyclerview:recyclerview:1.0.0@aar")
    "jvmMainCompileOnly"(files(provider { android.map { zipTree(it).matching { include("classes.jar") } } }))
    "jvmMainCompileOnly"(libs.android.stubs)
    "jvmMainCompileOnly"(libs.lifecycle.viewmodel.savedstate)
    constraints {
        "jvmMainApi"("androidx.lifecycle:lifecycle-viewmodel:${libs.versions.minLifecycle.get()}")
    }
}
