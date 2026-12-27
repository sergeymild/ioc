plugins {
    id("org.jetbrains.kotlin.jvm")
    id("com.ioc.di")
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    api(project(":api"))
    testImplementation(libs.junit)
}
