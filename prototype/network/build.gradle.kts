plugins {
    id("org.jetbrains.kotlin.jvm")
    id("com.ioc.di")
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    api(libs.retrofit)
    implementation(libs.okhttp)
    testImplementation(libs.junit)
    testImplementation(libs.mockwebserver)
}
