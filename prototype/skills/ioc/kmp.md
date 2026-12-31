# Kotlin Multiplatform

Targets: `jvm`, Android (`com.android.kotlin.multiplatform.library`), `iosArm64`,
`iosSimulatorArm64`. JS and Wasm are not supported: a project with such a target and
`com.ioc.di` does not resolve.

## Code

Declare the interface and the class that uses it in `commonMain`, one implementation per
platform. Nothing to call on start, in Kotlin or in Swift.

```kotlin
// commonMain
interface DeviceName {
    fun name(): String
}

class Greeting {
    @Inject
    private lateinit var device: DeviceName
}

// androidMain, jvmMain, iosMain
class IosDeviceName : DeviceName {
    override fun name(): String {
        return "iOS"
    }
}
```

## Gradle

Every module with `@Inject`, `@Dependency`, qualifiers or implementations applies `com.ioc.di`. The runtime is
added to `commonMain` by itself.

| Program | Who has the graph | What to write |
|---|---|---|
| Android app | the application module | nothing |
| Desktop or server | a module with the `application` plugin or `jvm { binaries { executable { } } }` | nothing |
| Compose Desktop (`compose.desktop.application`) | that module | nothing |
| Any other JVM program | that module | `ioc { graph.set(true) }` |
| iOS by Swift export | that module | nothing |
| iOS | a module with `binaries.framework` or `binaries.executable`; a target without them never | nothing |
| Tests | every test compilation | nothing |

Swift export needs `swiftExport { moduleName.set("…") }` for the graph. The `export { swift { } }`
DSL of Kotlin 2.5.0 is not supported yet: use `binaries.framework`, or `swiftExport { moduleName }`
while Kotlin has it.

`ioc { graph }` does not reach the Android target of a shared module. A module with
`binaries.framework` whose implementations live elsewhere needs `ioc { graph.set(false) }`. A
framework may depend on a module with a framework of its own, its graph wins over that one.

Put `@Dependency` of a provider, `@Singleton` and qualifiers on the `actual` declaration. On the `expect` one
alone they are not read, and nothing reports a lost `@Singleton` or qualifier.

## Compose Multiplatform

`inject()`, `@Screen`, `Navigator` and `AppNavigation` work in `commonMain`, see
[navigation.md](navigation.md). Take ViewModels with `inject()` or, with [values of the screen](SKILL.md#values-of-the-screen), `injectXViewModel(id)`, never a field. The module applies
`org.jetbrains.compose`, the Compose compiler plugin and `com.ioc.di`; with screens also the
serialization plugin and `api("com.ioc:runtime-navigation:2.0")`. For `SavedStateHandle` add
`org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-savedstate` to `commonMain`.

`App()` with `AppNavigation` stays in `commonMain`. Each program calls it: `setContent` in an
Android activity, `Window` on desktop, `ComposeUIViewController` on iOS. iOS needs
`CADisableMinimumFrameDurationOnPhone` = `true` in `Info.plist`. Android modules need `compileSdk`
37.1 with Compose 1.13. On iOS Compose 1.13.0 does not restore saved state after the system has
killed the app.

Test with `runComposeUiTest` in a source directory of `jvmTest` and `iosTest`, not `commonTest`
if the module has an Android host test.

## Tests

A fake class in `commonTest` replaces the implementation on every platform.
`jvmTest`, `testAndroidHostTest` (needs `withHostTest {}`) and `iosSimulatorArm64Test` each
build their own graph.

## Errors

A platform without an implementation does not compile, with the usual `No implementation of`
text, in the module that has the graph.

| Message | Fix |
|---|---|
| `Cannot inject the ViewModel X into C.m. ViewModel fields work only on Android and the JVM so far.` | Move the field to `androidMain` code. |
| `Unresolved reference 'inject'` | The module needs the Compose compiler plugin. |
| At run time: `Cannot build X, this program has no graph. Requested by C.m. Set ioc { graph.set(true) } in the module that builds the framework or executable.` | The module of the program has `graph.set(false)` or is not recognised as a program, see the table above. |
| At run time on the JVM: `NoClassDefFoundError: com/ioc/generated/Graph` | The same, met by an `@Inject` field. |
| In a preview: `AppNavigation() does not work in a preview` | The module has no graph. Preview one screen. |

The sample: [kmp-shared](../../kmp-shared), [kmp-data](../../kmp-data),
[kmp-desktop](../../kmp-desktop), [kmp-ios](../../kmp-ios), [cmp-details](../../cmp-details),
`CmpActivity` and `KmpActivity` in [app](../../app).
