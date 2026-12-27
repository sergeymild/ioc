plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.ioc.di")
}

kotlin {
    jvmToolchain(21)
}

compose.desktop {
    application {
        mainClass = "com.example.kmp.desktop.MainKt"
    }
}

dependencies {
    implementation(project(":kmp-shared"))
    implementation(compose.desktop.currentOs)
}
