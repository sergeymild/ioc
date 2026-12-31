plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.ioc.di")
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    api("com.ioc:runtime-navigation:2.0")
}
