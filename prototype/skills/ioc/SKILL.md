---
name: ioc
description: Use when writing or testing Kotlin code in a project with the com.ioc.di Gradle plugin - adding dependencies, implementations, providers, qualifiers, Lazy, ViewModels, Compose inject() or test fakes, or fixing its compile errors.
---

# ioc: compile-time DI

The compiler plugin builds the graph. You only mark where a dependency goes. All annotations are in `com.ioc`: `Inject`, `Dependency`, `Singleton`, `Qualifier`, `ScreenContext`, `Screen`. `Lazy` is `kotlin.Lazy`.

## Decision table

| Need | Write |
|---|---|
| A value in a screen or other class the framework creates | `@Inject lateinit var repo: UserRepo` |
| A value in your own class | a primary constructor parameter |
| An implementation of an interface or abstract class | just `class UserRepoImpl(...) : UserRepo`, no annotation |
| A concrete class | nothing, request it by its type |
| One of several implementations without a qualifier | a `@Dependency fun` that returns it |
| One object per process | `@Singleton` on the class or the provider function |
| A second implementation | a qualifier on the class and on every place that asks for it |
| Create later, or break a cycle | `Lazy<T>` |
| A ViewModel | `class XViewModel(...) : ViewModel()` and `@Inject lateinit var model: XViewModel` |
| A ViewModel of one custom View | the same field in the `View`, read in `onAttachedToWindow` or later |
| Activity extras or fragment arguments in a ViewModel | a `SavedStateHandle` constructor parameter |
| A dependency or ViewModel in a composable | `repo: UserRepo = inject()` (`import com.ioc.inject`), a parameter or a local; pass it by hand in tests and `@Preview` |
| An id or other value of the screen in a ViewModel | a constructor parameter, `model: XViewModel = injectXViewModel(id)`, read [below](#values-of-the-screen) |
| Navigation between Compose screens: routes, `@Screen`, `Navigator`, their errors | read [navigation.md](navigation.md) |
| A fake in a unit test | `class FakeRepo : Repo` in test sources |
| A third-party object that needs setup | `@Dependency fun`, top-level |
| The context or activity of the current screen (theme, dialogs, permissions) | `@ScreenContext val context: Context` or an `Activity` parameter, read [screen-context.md](screen-context.md) |
| A string, number or setting | `@Dependency` top-level `val` with a qualifier; per build type, in `src/debug`, `src/release` and so on |
| Kotlin or Compose Multiplatform: desktop, Android, iOS | read [kmp.md](kmp.md) |

## Declare and request

```kotlin
interface UserRepo {
    fun userName(): String
}

class Database

class UserRepoImpl(val db: Database) : UserRepo {
    override fun userName(): String {
        return "user"
    }
}

class ProfileScreen {
    @Inject
    lateinit var repo: UserRepo
}
```

`ProfileScreen()` already has `repo` filled. A request for an interface or abstract class takes the only implementation: a public or internal Kotlin class, not an `object`, enum, inner, generic or value class, with such a primary constructor. Decorators and classes built by hand count too; local, anonymous and Java classes and what Android creates (`Context`, `BroadcastReceiver`, `ContentProvider`, `Fragment`, `View` subclasses) do not. Two need qualifiers. A class that is not abstract is built itself, with a qualifier a subclass that has it is taken. The interface can be in one module and the implementation in another that the screen's module does not depend on. The app module only has to depend on it, directly or through other modules.

Second implementation, with your own annotation or with `@Qualifier("name")`:

```kotlin
@Qualifier
annotation class Online

@Online
class OnlineUserRepo : UserRepo { ... }

class Sync(@Online val repo: UserRepo)

class OtherScreen {
    @Inject
    @Qualifier("cache")
    lateinit var cached: UserRepo
}
```

Put your own annotation in a module that both sides see, next to the interface. A class with a qualifier only answers a request with that qualifier.

Providers, `@Dependency` on a top-level function or property only. The return type and qualifier are the key; a supertype gets the provider only when the returned class is its one implementation:

```kotlin
@Dependency
@Singleton
fun retrofit(@BaseUrl url: String): Retrofit {
    return Retrofit.Builder().baseUrl(url).build()
}

// src/debug/kotlin, and the same in every other build type
@Dependency
@BaseUrl
val baseUrl = "https://debug.example.com/"
```

A provider wins over a found class and the constructor. Without `@Singleton` a function runs for every request. `kotlin`, `java` and `javax` types need a qualifier. The graph does not see what a function creates itself: a cycle through it overflows the stack, a cached object may be reported as a cycle. Use `Lazy` on one side. A cycle:

```kotlin
@Singleton
class Player(val playlist: Playlist)

@Singleton
class Playlist(val player: Lazy<Player>)
```

Make both `@Singleton`, else `value` is a new object. Never read a `Lazy` in a constructor or `init` block.

A module that uses these annotations or has implementations applies the plugin in its `build.gradle.kts`: `id("com.ioc.di")`. It adds the runtime itself, and `inject()` where the Compose compiler plugin is applied. A module with a `SavedStateHandle` also needs `androidx.lifecycle:lifecycle-viewmodel-savedstate`.

## Values of the screen

The build writes `injectXViewModel(...)` for a ViewModel with data in its constructor. Data is what the screen passes: `String`, numbers, `Boolean`, arrays, `Pair`, `Triple`, Kotlin lists, sets and maps, ranges, `Duration`, function types, enums, data and value classes of the build. The graph gives the rest: ordinary classes, interfaces, `SavedStateHandle`, `Navigator`, routes, qualified parameters, `@Singleton` classes and types that an unqualified `@Dependency` returns.

- Annotate nothing and do not write the function yourself. Import it from the package of the ViewModel; `Outer.Model` gives `injectOuterModel`. Types and names are those of the constructor. A default is copied only when it is a literal, `null`, `emptyList()` and the like, or `Type.CONSTANT` of the project; a parameter with another default is not in the function.
- A ViewModel without data: `inject()`. `inject()` takes no values.
- The values are used when the ViewModel is created. `key = id` for several in one screen or sheets that share `CreationExtras` (`viewModelKey` when a value is named `key`).
- The ViewModel's module needs `com.ioc.di` and the Compose compiler plugin. Its base classes and data types are Kotlin sources of the project, in modules with the plugin, not of libraries or of code generated into `build/`.
- No function for an abstract, sealed, inner, generic, private, `expect` or `actual` class, a private constructor, a `vararg` parameter, or when every value has a default.
- A `@Dependency` of a data type needs its type written out or a constructor call as its body, else a call of the function fails.
- After a change of a constructor, build before relying on the IDE.

## ViewModel of a View

| What happens | The ViewModel |
|---|---|
| View removed, fragment on the back stack, list row scrolled away, dialog dismissed | cleared; attached again, a new one |
| View moved to another container in the same main looper message | stays; into another activity or fragment: a new one |
| Rotation, the view can be told apart (below) | the same instance, else a new one |
| Activity or fragment gone for good | cleared |

Kept through rotation: `android:id` from resources (not `generateViewId()`), in an activity or fragment view tree, not in a `RecyclerView` or `AdapterView`, no view of the same class and ids beside it, view attached by the first layout (read it whenever you like).
A list row loses it when it scrolls away: do not read it in `onBindViewHolder`, keep lasting state in the screen's ViewModel. No `SavedStateHandle`. In `onAttachedToWindow` return early `if (isInEditMode)`. Reading before attach, after the view left, or without an activity or fragment throws `IllegalStateException`.

## Do not

- Do not write factories, DI modules or components, or a provider for a class the graph can
  construct itself. Do not call `Graph` or anything in `com.ioc.generated`.
- Do not write a ViewModel factory or use `by viewModels()`. Do not pass a ViewModel to a constructor. Inject it into a `ComponentActivity`, `Fragment` or `View` field; in a screen read it in `onCreate` or later.
- Do not put `@Inject` on a `val`, a nullable `var`, a constructor or Java code.
- Do not add a provider for a parameter whose default value is good enough: the graph uses the default when it has nothing for the type (`index.txt`: `-> default`). A ViewModel parameter of an enum, data or value class with a default always keeps it, unless a `@Dependency` or a qualifier gives the value.
- Do not provide `Context` or `Application`: on Android a request without a qualifier gets the application (the plugin finds the application itself, but not while it is constructed, so an `Application` gets its `@Inject` fields at `onCreate`; a unit test that needs it runs with Robolectric or has a `@Dependency` fake). Do not request your own `Application`, `Activity` or `Service` subclass: `is created by Android`. Do not expect `object` or generic types to be injected.
- Do not use `viewModel()` or `remember` to get dependencies, write `inject()`. To share a ViewModel, the activity has `@Inject override lateinit var` for a property of an interface, fragments cast `requireActivity()` to it.

## Test with a fake

Put the fake in the test sources of the module whose tests you run, or in `testFixtures` to share it. No setup code. Any named class there that implements a requested type becomes the fake for the whole module, a spy of one test too: it replaces the main implementation with the same type and qualifier.

```kotlin
// src/test/kotlin
class FakeUserRepo : UserRepo {
    override fun userName(): String {
        return "fake"
    }
}

class ProfileScreenTest {
    @Test
    fun `gets the fake repository`() {
        assertEquals("fake", ProfileScreen().repo.userName())
    }
}
```

- A qualified request needs a fake with the same qualifier.
- One fake per type and qualifier, else the compilation fails. A helper that must not replace anything is private, anonymous or qualified.
- A public or internal `object` that implements a requested type, or a class that cannot be built, fails the compilation: change it or return it from a `@Dependency`.
- A fake can be a `@Dependency` function or property too.
- A test class may have `@Inject` fields. To check a fake, cast: `(screen.repo as FakeUserRepo).calls`.
- A missing implementation throws `IllegalStateException` when the test runs.
- `@Singleton` objects live as long as the test JVM, so tests share them.
- The module needs a test library, for example `testImplementation("junit:junit:4.13.2")`.
- Run one class: `./gradlew :feature:test --tests <class>` (Android: `testDebugUnitTest`).
- Fakes in an app's `androidTest` are not used.

## Check the graph

The full graph is built when the app module compiles (`./gradlew :app:compileDebugKotlin`), and for unit tests when the module's tests compile. A library's main code alone is not checked. A JVM program without the `application` plugin, `binaries.executable` or `compose.desktop.application` needs `ioc { graph.set(true) }`.

Read `<module>/build/ioc/<compilation>/index.txt` (KMP: `ioc/<target>/<compilation>/`; who gets what, unused providers) and
`Graph.kt` (the construction as readable Kotlin, singletons are marked `// singleton`). `<compilation>` is `main`, `debug`, `test`,
`debugUnitTest` and so on.

## Errors

`X` is a type, `C.m` a place (in Compose the function and the parameter or variable), `Requested by A.b -> C.d` the path to it. No file or line.

| Message starts with or contains | Fix |
|---|---|
| `No implementation of X` + `Add a @Dependency ... function or property` | Add a provider that returns X, with the shown qualifier. |
| `No implementation of X` + `Add a ... class that implements it` | Add such a class, with the shown qualifier. If there is one, check that its module applies the plugin, that the app module depends on it and that the class is not private. |
| `No implementation of` + `Implementations with other qualifiers:` | Use one of the listed qualifiers on the request, or add an implementation with yours. |
| `Several implementations of X:` | Give all but one a qualifier, or add a `@Dependency fun` that returns the wanted one. Of two providers (`name()`) keep one. |
| `is an object`, `is an enum`, `is generic`, `is not public or internal`, `has no public or internal primary constructor`, `is created by Android` and the like | Change the named class, or return the value from a `@Dependency` function or property of the shown type. |
| `The test file ... hides the file of` | Rename the test file or change its `@file:JvmName`. |
| `returns the @Singleton class` | Put `@Singleton` on the function; turn a getter into a function. |
| `Dependency cycle:` | Make one parameter or field in the chain `Lazy<...>`, mark the classes of the cycle `@Singleton` and read `value` in a function, not in a constructor. |
| `Cannot build X.`, `it needs a qualifier` | Add a `@Dependency` function that returns X; a `String` or number needs a qualifier there and on the request. |
| `top-level function or property`, `public or internal`, `does not support`, `needs a non-null return type`, `needs a value to provide`, `cannot provide` | Use a public or internal top-level function or property with a non-null, non-generic type. A ViewModel, `SavedStateHandle` and `Lazy` are not provided. |
| `@Inject needs a lateinit var`, `is not supported in the local class`, `does not support the type of`, `inject() needs a known type`, `without import com.ioc.inject`, `already changed by the Compose compiler plugin` | A `lateinit var` of a class or interface type, or `Lazy` of one, in a class outside a function; `inject()` takes the same types, non-null, and needs `import com.ioc.inject`. For `already changed by the Compose compiler plugin`, use `freeCompilerArgs.add`, not `set`. |
| `needs a concrete class`, `needs to override onCreate()` | `@Singleton` only on a class that can be created; remove `final` from `onCreate` of the base `Application`. |
| `Pass the value to inject...(...)`, `No inject...(...) passes it` | Call the generated function instead of `inject()`. If there is none, see [Values of the screen](#values-of-the-screen). |
| `the generated function cannot take it` | Move the type to a module of the project with `com.ioc.di`, or return it from a `@Dependency`. |
| `'PassKeyByName' was expected` | `inject()` takes no values: call the generated function, or write `inject(key = ...)`. |
| `but the graph did not find the call` | Import the generated function by its name. |
| `would both get this name` | Rename one of the two ViewModels. |
| `returns ... too` | Write the return type of the `@Dependency` where the ViewModel's module sees it, or give it a qualifier. |
| `the graph has no code for it` | Apply `com.ioc.di` to the module that calls the generated function. |
| `does not take the values of` | Give the fake or subclass the named parameters, with the same types. |
| `takes a key only` | A `key` only for a ViewModel. |
| `Several qualifiers on`, `needs BINARY or RUNTIME retention`, `is lost in other modules` | One qualifier per place, no `SOURCE` retention, no default for a qualifier parameter. |
| `has the qualifier`, `has @Singleton` | Only on a class or a top-level `@Dependency`: add `@Dependency` to the function or property, else remove the annotation. For `inject() is not its whole value`, set the qualified variable to `inject()` itself. |
| `is not a ViewModelStoreOwner`, `needs a ViewModelStoreOwner`, `is implemented by the ViewModel`, `@Singleton is not allowed on the ViewModel` | Put a field of the ViewModel class itself into an activity, fragment or View, without `@Singleton`. |
| `SavedStateHandle is not available in the ViewModel of a View` | Pass the data from the View, or move the ViewModel to an activity or fragment. |
| `A ViewModel cannot be a constructor parameter`, `SavedStateHandle is only available` | Inject the ViewModel into the activity or fragment; take `SavedStateHandle` in its constructor. |
| `Lazy<T> needs a class that the graph creates`, `Lazy<T> does not support` | `Lazy` only of what the graph creates; never of a ViewModel or `SavedStateHandle`. |

## Traps the compiler does not report

- `lateinit property ... has not been initialized`: the module has no `com.ioc.di` plugin, or the field is in Java.
- Reading a `Lazy` in a constructor or `init` block inside a cycle: with `@Singleton` it throws
  `IllegalStateException` (`X is requested while it is being created.`), and two threads
  may block each other; without it the stack overflows. Read it later, in a function.
- A library built without the plugin loses a qualifier written only on a property or field.
- A cycle or missing implementation that nothing requests is not reported.
- `null` from a Java provider: a field is "not initialized", a constructor throws, `Lazy` gives `null`.
