# Changing the plugin

This file is about the plugin itself. To use the library in code, read
[prototype/skills/ioc/SKILL.md](prototype/skills/ioc/SKILL.md). How it works:
[prototype/ARCHITECTURE.md](prototype/ARCHITECTURE.md).

## Layout

| Path | What |
|---|---|
| `prototype/di/runtime` | annotations and runtime helpers |
| `prototype/di/runtime-compose` | `inject()` for Jetpack Compose |
| `prototype/di/runtime-navigation` | `Route`, `@Screen`, `Navigator` and `AppNavigation` |
| `prototype/di/compiler-plugin` | the Kotlin compiler plugin and its tests |
| `prototype/di/gradle-plugin` | the Gradle plugin and its TestKit tests |
| `prototype/api`, `data`, `wiring`, `feature`, `profile`, `network`, `compose`, `routes`, `users`, `details`, `posts`, `app` | the sample that uses the plugin |
| `prototype/kmp-data`, `kmp-shared`, `kmp-desktop`, `kmp-ios`, `cmp-details` | the Kotlin and Compose Multiplatform sample, `kmp-ios` is the Xcode project |
| `benchmarks` | the comparison with other DI frameworks, [benchmarks/README.md](benchmarks/README.md) |

## Commands

Run from `prototype/`. `./gradlew` runs Gradle on JDK 25 and downloads it as
`gradle/gradle-daemon-jvm.properties` says. With `-p di` Gradle runs on the current JDK. An
installed JDK 21 is required: the plugin and the JVM modules use it as their toolchain. The
sample and the Android TestKit tests need an Android SDK in `ANDROID_HOME`.

iOS needs a Mac with Xcode. `KmpTest` links iOS binaries, and runs them only with
`-PiosDevice=<UDID>` of a booted simulator, without it those checks are skipped. Gradle must
never pick a simulator itself. The runtime has iOS targets, so the first build downloads
Kotlin/Native.

```bash
./gradlew -p di :compiler-plugin:test --tests 'com.ioc.compiler.LazyTest'
./gradlew -p di :gradle-plugin:test --tests 'com.ioc.gradle.UnitTestGraphTest'
./gradlew -p di test
./gradlew :feature:test :network:test :profile:testDebugUnitTest :app:testDebugUnitTest
./gradlew :app:assembleDebug
./gradlew -p di :gradle-plugin:test --tests 'com.ioc.gradle.KmpTest' -PiosDevice=<UDID>
./gradlew :kmp-shared:jvmTest :kmp-shared:testAndroidHostTest :kmp-shared:iosSimulatorArm64Test -PiosDevice=<UDID>
./gradlew :kmp-desktop:run
xcodebuild -project kmp-ios/KmpSample.xcodeproj -target KmpSample -sdk iphonesimulator build
```

The first two are targeted runs, `-p di test` is the full set of the plugin. The next two check
the sample, the rest the Multiplatform part. `gradle-plugin:test` publishes the five modules to
`di/build/repo` first.

## Version

`version` in `di/build.gradle.kts` is the one of all five modules. The Gradle plugin reads it from
the manifest of its jar, the TestKit tests get it as the `version` system property. The sample's
`com.ioc` coordinates in `routes`, `posts`, `kmp-shared` and `cmp-details`, the README, the skill and
[CHANGELOG.md](CHANGELOG.md) are changed by hand. Find them with
`git grep -nE -e 'runtime-navigation:[0-9]|version [0-9]|--branch [0-9]'`.

A release is a commit on `master` with the full set of tests green, a tag with the bare version
(`2.0`) and a GitHub release with the section of the changelog as its text. Nothing goes to a Maven
repository. The tags 1.x are the old library on kapt.

## Which test

1. A compiler-plugin test (`di/compiler-plugin/src/test`) compiles sources in process with
   `compile()` from `Compiler.kt`. It is fast. Use it for errors, generated behaviour, report
   and `Graph.kt` text, and for two modules through the `library` argument.
2. A TestKit test (`di/gradle-plugin/src/test`, `Fixture.kt`) runs a real Gradle build. It is
   slow. Use it only for what needs Gradle: hidden modules, external libraries, incremental
   rebuilds, Android variants, test source sets.
3. The sample is for behaviour on a device and for examples in the docs.

## Rules seen in the code

- No comments in Kotlin code.
- A compile error says what is wrong, then `Requested by A.b -> C.d.` if there is a path, then
  what to do. Classes are named in full, places as `Class.member`. Sentences end with a period.
- Tests assert the whole error text, not a part of it. Some old tests use `contains` with a
  full sentence. New tests compare the list of `e:` lines, as `CycleTest` and `LazyTest` do.
- A rebuild test compares the incremental result with a clean build
  (`Fixture.assertIncrementalBuild`).
- A test that fails is not adjusted to the output. Find out whether the code or the expectation
  is wrong.

## Traps

- TestKit fixtures turn file watching off (`org.gradle.vfs.watch=false` in the fixture's
  `gradle.properties`). Gradle can learn of a file change milliseconds after its up-to-date
  check, and a rebuild test then sees a stale result. Keep it off in every new fixture.
- After a change in `di/` do a Gradle sync in the IDE, or it keeps the old plugin.
- A new annotation or `IndexEntry` field changes what libraries write and what the graph reads.
  Change `IndexIrExtension`, `Graph.entries` and `Annotations.kt` together.
- `Graph` resolves and reports, `GraphWriter` generates the code. Keep them apart.
- An iOS test binary uses the test graph. What only the program graph does, such as the screen
  list, is checked by linking an executable, see `ComposeMultiplatformTest`.
- Implementations are not indexed, the graph finds them with `Discovery`. `KlibDiscovery` uses
  internal compiler API, check it on a Kotlin upgrade.
- A change in what the graph reads from classes may need a change in `Abi.kt` (what of a class is
  hashed) and in `Reach.kt` (which classes are hashed at all), or an incremental build keeps the old
  graph and the app fails at run time. When in doubt `Reach.kt` takes the class: an extra rebuild
  is cheap, a stale graph is not. Add a case to `ReachRebuildTest`, both when the graph has to be
  compiled again and when it must not be.
- A singleton is a static field of `Graph` on the JVM and Android and a property with a `Lazy` on
  iOS. A change in one needs the other. Do not bring back a class, a `Lazy` or a lambda per
  singleton on the JVM.
- A change that may cost start-up, size or build time is measured with [benchmarks/](benchmarks),
  against the variant `none` in the same run. A timed build counts only on a quiet machine, and a
  laptop with a closed lid falls asleep in the middle of it. `RESULTS.md` below its introduction is
  written by `tables.py`, do not edit it by hand.
- Code that differs by platform is chosen by `IrPluginContext.callsGraph`. The compiler tests
  are JVM only, the other side runs in `KmpTest`, `ComposeMultiplatformTest` and the sample's
  `iosSimulatorArm64Test`.
- Every top-level property that the plugin adds on iOS needs `@EagerInitialization`: a read from
  a function of `Graph` does not initialize its file.
- With `kotlin.incremental.native=true` two generated files must not have the same name.
- The source set `di/gradle-plugin/src/parser` is the only code that sees `kotlin-compiler-embeddable`.
  Its classes go into the plugin jar but run in a worker with that compiler on its class loader. Do
  not use compiler classes in `src/main`: the build script classpath does not have them.
- The names of the values of the screen are decided once, by the generator, and written into
  `@PassedArguments`. The compiler reads them there and `Graph` matches parameters by name. Do not
  derive them again from the constructor.
- A change of what counts as data goes to `isData` in `ModuleSources.kt`, to `dataKind` and
  `passHint` in `Graph.kt`, to both test files (`ViewModelFunctionsTest`, `ViewModelValuesTest`), and
  to the lists in the README and the skill. `ViewModelValuesTest` and `ViewModelKeyTest` write the
  generated function by hand, keep it in step with `ModuleSources.signature`.
- The parser sees only the files that `SourceSelection.kt` selects. What `ModuleSources.kt` newly
  reads from another file, the selection must select. Add a case to
  `di/gradle-plugin/src/test/resources/selection.txt`.
- A user-visible change updates [README.md](README.md), the skill and [CHANGELOG.md](CHANGELOG.md).
