# Changelog

## Unreleased

- An incremental build after a change in a module is faster: only that module is read again, not
  every library on the classpath.

## 0.2

The changes since the first prototype. Not published, use it from source.

### Added

- `@Dependency` on a top-level function or property: third-party objects, values, settings per
  build type.
- Default values of parameters are used when the graph has nothing for the parameter.
- On Android `Context` and `Application` without setup.
- `@ScreenContext` gives the context of the screen, an `Activity` parameter gives its activity.
- ViewModels in fragments and in custom Views.
- `inject()` in composables, with values and a key for a ViewModel.
- Navigation between Compose screens: `Route`, `@Screen`, `Navigator`, `AppNavigation()`.
- Kotlin Multiplatform (JVM, Android, `iosArm64`, `iosSimulatorArm64`) and Compose Multiplatform.
- Fakes and providers in `testFixtures`.
- The sample app is a catalog of examples.

### Changed

- An implementation needs no annotation. `@Dependency` no longer goes on a class, remove it there.
- Every module with implementations applies `com.ioc.di`.
- In tests any named class of the test sources that implements a requested type is the fake.
- The `@Inject` fields of an `Application` subclass are filled at `onCreate`, not by the
  constructor.
- In an activity, a fragment or a View the JVM field of an `@Inject` property is private, Java code
  uses the getter and the setter.
- A request for your own `Application`, `Activity`, `Service`, `BroadcastReceiver` or
  `ContentProvider` subclass is a compile error.

### Removed

- The old library on kapt (up to 1.2.10). It stays in the git tags and in the history.

## 0.1

The first prototype, never published. For Android and the JVM: `@Inject` fields, constructor
parameters, `@Dependency` classes, `@Singleton`, qualifiers, `Lazy`, ViewModels of activities with
`SavedStateHandle`, fakes in test sources and a readable graph.
