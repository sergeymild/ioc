dependencies {
    "compileOnly"(libs.kotlin.compiler)
    "testImplementation"(libs.kotlin.compiler)
    "testImplementation"(libs.kctfork)
    "testImplementation"(libs.junit)
    "testImplementation"(project(":runtime"))
    "testImplementation"(project(":runtime-compose"))
    "testImplementation"(libs.compose.compiler)
    "testImplementation"(libs.serialization.compiler)
    "testImplementation"(project(":runtime-navigation"))
    "testImplementation"(libs.lifecycle.runtime)
    "testImplementation"(libs.lifecycle.viewmodel.savedstate)
}

publishing {
    publications {
        create<MavenPublication>("maven") {
            from(components["java"])
        }
    }
}

tasks.named<Test>("test") {
    maxParallelForks = 4
    testLogging {
        events("passed", "failed", "skipped")
    }
}
