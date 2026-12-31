# Changelog

## 2.0

The number follows 1.2.10, the last version of the old library on kapt, which this one replaces.
After 0.2 and 0.3 change the version of `com.ioc:runtime-navigation` and the calls of `inject()`
that pass values.

- A ViewModel with data in its constructor gets a generated composable, such as
  `injectPostDetailsViewModel(postId, tab)`, with the types, names and simple defaults of the constructor.
  Services still come from the graph.
- A ViewModel parameter of an enum, data or value class with a default now keeps that default, with
  `inject()` too, unless a `@Dependency` or a qualifier gives the value. Before, the graph built the
  class with the defaults of its own constructor.
- `inject()` no longer takes values. Replace `model: EditNoteViewModel = inject(id)` with
  `injectEditNoteViewModel(id)` and `inject(id, key = sheet)` with
  `injectEditNoteViewModel(id, key = sheet)`, and import the function. `inject()` and
  `inject(key = sheet)` stay. A fake of such a ViewModel needs the parameters of the function, with
  the same names and types.
- An incremental build after a change in a module is faster: only that module is read again, not
  every library on the classpath.
- On the JVM and Android a `@Singleton` is a static field of the graph, without a holder class, a
  `Lazy` and a lambda per singleton. The `@Inject` fields of an `Application` subclass have no
  `Lazy` either.
- A change in a module that the graph cannot reach, such as a new class that implements nothing, no
  longer compiles the module with the graph again. A new exception, `Parcelable`, subclass of a
  JDK or Android class or file with top-level declarations still does.
- [benchmarks/](benchmarks) compares the library with Dagger, Hilt, Koin, Metro and kotlin-inject.
  In it a cold start takes as long as without DI and the release APK is not larger. In its
  `medium` project most incremental builds take 0.1 to 0.2 s longer, a build after a change in a
  ViewModel that takes data from the screen, or in a class that its constructor names, about 0.5 s.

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
