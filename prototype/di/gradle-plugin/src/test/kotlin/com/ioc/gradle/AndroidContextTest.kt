package com.ioc.gradle

import org.gradle.testkit.runner.GradleRunner
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

private const val MESSAGE = "Cannot build android.content.Context, there is no Android application. " +
    "In an app, read it in Application.onCreate or later. In a unit test, run the test with Robolectric " +
    "or add a @Dependency function or property that returns it to the test sources."

class AndroidContextTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `gives the application context in unit tests and builds a release with R8`() {
        val root = folder.newFolder("context")
        val project = Fixture(root)
        val repo = System.getProperty("repo")
        project.write(
            "settings.gradle.kts",
            """
            dependencyResolutionManagement {
                repositories {
                    maven(url = "$repo")
                    google()
                    mavenCentral()
                }
            }
            rootProject.name = "context"
            """
        )
        project.write(
            "gradle.properties",
            "org.gradle.jvmargs=-Xmx2g\norg.gradle.configuration-cache=true\norg.gradle.vfs.watch=false\n" +
                "android.useAndroidX=true"
        )
        project.write(
            "build.gradle.kts",
            """
            buildscript {
                repositories {
                    maven(url = "$repo")
                    google()
                    mavenCentral()
                }
                dependencies {
                    classpath("com.android.tools.build:gradle:${System.getProperty("agpVersion")}")
                    classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:${System.getProperty("kotlinVersion")}")
                    classpath("com.ioc:gradle-plugin:$VERSION")
                }
            }

            apply(plugin = "com.android.application")
            apply(plugin = "com.ioc.di")

            configure<com.android.build.api.dsl.ApplicationExtension> {
                namespace = "fixture.context"
                compileSdk = 37
                defaultConfig.minSdk = 24
                defaultConfig.targetSdk = 35
                testOptions.unitTests.isIncludeAndroidResources = true
                buildTypes.getByName("release").isMinifyEnabled = true
                buildTypes.getByName("release").proguardFiles(
                    getDefaultProguardFile("proguard-android-optimize.txt")
                )
            }

            dependencies {
                "testImplementation"("junit:junit:4.13.2")
                "testImplementation"("org.robolectric:robolectric:${System.getProperty("robolectricVersion")}")
            }
            """
        )
        project.write(
            "src/main/AndroidManifest.xml",
            """
            <manifest xmlns:android="http://schemas.android.com/apk/res/android">
                <application android:name=".App">
                    <receiver android:name=".Alarm" android:process=":alarm" android:exported="false" />
                    <provider
                        android:name=".Files"
                        android:authorities="fixture.context.files"
                        android:exported="false" />
                </application>
            </manifest>
            """
        )
        project.write(
            "src/main/kotlin/App.kt",
            """
            package fixture.context

            import android.app.Application
            import android.content.BroadcastReceiver
            import android.content.ContentProvider
            import android.content.ContentValues
            import android.content.Context
            import android.content.Intent
            import android.database.Cursor
            import android.net.Uri
            import com.ioc.Inject

            class Notifier(val context: Context, val application: Application)

            class App : Application() {
                @Inject
                lateinit var notifier: Notifier

                var seen: Context? = null

                override fun onCreate() {
                    super.onCreate()
                    seen = notifier.context
                }
            }

            class Screen {
                @Inject
                lateinit var notifier: Notifier
            }

            class Alarm : BroadcastReceiver() {
                @Inject
                lateinit var notifier: Notifier

                override fun onReceive(context: Context, intent: Intent) {
                }
            }

            class Files : ContentProvider() {
                @Inject
                lateinit var notifier: Notifier

                override fun onCreate(): Boolean {
                    return notifier.context.packageName == "fixture.context"
                }

                override fun query(
                    uri: Uri,
                    projection: Array<out String>?,
                    selection: String?,
                    selectionArgs: Array<out String>?,
                    sortOrder: String?
                ): Cursor? {
                    return null
                }

                override fun getType(uri: Uri): String? {
                    return null
                }

                override fun insert(uri: Uri, values: ContentValues?): Uri? {
                    return null
                }

                override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
                    return 0
                }

                override fun update(
                    uri: Uri,
                    values: ContentValues?,
                    selection: String?,
                    selectionArgs: Array<out String>?
                ): Int {
                    return 0
                }
            }
            """
        )
        project.write(
            "src/test/kotlin/RobolectricContextTest.kt",
            """
            package fixture.context

            import android.app.Application
            import org.junit.Assert.assertSame
            import org.junit.Test
            import org.junit.runner.RunWith
            import org.robolectric.Robolectric
            import org.robolectric.RobolectricTestRunner
            import org.robolectric.RuntimeEnvironment
            import org.robolectric.annotation.Config

            @RunWith(RobolectricTestRunner::class)
            class RobolectricContextTest {
                @Test
                fun `an application of its own`() {
                    val app = RuntimeEnvironment.getApplication() as App

                    assertSame(app, app.seen)
                    assertSame(app, app.notifier.application)
                    assertSame(app, Screen().notifier.context)
                    assertSame(app, Alarm().notifier.context)
                    assertSame(app, Robolectric.setupContentProvider(Files::class.java).notifier.context)
                }

                @Test
                @Config(application = Application::class)
                fun `no application of its own`() {
                    val app = RuntimeEnvironment.getApplication()

                    assertSame(app, Screen().notifier.context)
                    assertSame(app, Alarm().notifier.application)
                }
            }
            """
        )
        project.write(
            "src/test/kotlin/PlainContextTest.kt",
            """
            package fixture.context

            import org.junit.Assert.assertEquals
            import org.junit.Assert.assertThrows
            import org.junit.Test

            class PlainContextTest {
                @Test
                fun `says that there is no application`() {
                    val error = assertThrows(IllegalStateException::class.java) { Screen() }

                    assertEquals("$MESSAGE", error.message)
                }
            }
            """
        )

        GradleRunner.create()
            .withProjectDir(root)
            .withTestKitDir(File(System.getProperty("testKit")))
            .withArguments("testDebugUnitTest", "assembleRelease", "--quiet", "--max-workers=4")
            .build()
    }
}
