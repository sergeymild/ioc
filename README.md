# ioc

Compile-time dependency injection for Kotlin, built as a Kotlin compiler plugin.
You mark where a dependency goes. The compiler finds the implementation, builds the object graph
and checks it. There are no modules, components or factories to write, and no kapt or KSP.
The graph is made of direct constructor calls.

## Status

The library is in [prototype/](prototype), version 2.0. It can be used from source, it is
not published to any Maven repository. A project uses a checkout of this repository as a Gradle
included build of [prototype/di](prototype/di). From 2.0 on every version is a git tag and a
[release](https://github.com/sergeymild/ioc/releases), [CHANGELOG.md](CHANGELOG.md) lists what
changed. The tags 1.x are the old library on kapt, which this one replaces.

It is built and tested with Kotlin 2.5.0, Gradle 9.9.4 and Android Gradle Plugin 9.5.3.
In [prototype/](prototype) Gradle itself runs on JDK 25, which it downloads as
[gradle-daemon-jvm.properties](prototype/gradle/gradle-daemon-jvm.properties) says. The plugin and
the JVM modules compile with a JDK 21 toolchain, which has to be installed. The Android modules
compile on JDK 25 for Java 21.
Other versions are not tested. The library targets Android, the JVM and, in Kotlin Multiplatform,
iOS (`iosArm64`, `iosSimulatorArm64`). JS and Wasm are not supported.

## Setup

Clone this repository next to your project:

```bash
git clone --branch 2.0 https://github.com/sergeymild/ioc.git
```

`settings.gradle.kts` includes the build twice: once for the Gradle plugin, once for the
compiler plugin and the runtime. The path is relative to your project.
In [prototype/settings.gradle.kts](prototype/settings.gradle.kts) it is `includeBuild("di")`.

```kotlin
pluginManagement {
    includeBuild("../ioc/prototype/di")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

includeBuild("../ioc/prototype/di")
```

Root `build.gradle.kts` (drop the Android line for a pure JVM project):

```kotlin
buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        classpath("com.android.tools.build:gradle:9.5.3")
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.5.0")
    }
}

plugins {
    id("com.ioc.di") apply false
}
```

Apply the plugin in every module that has `@Inject`, `@Dependency`, qualifiers or
implementations: only the classes of modules with the plugin are found.
It adds the runtime dependency itself. A JVM module uses
`id("org.jetbrains.kotlin.jvm")` instead of the Android plugin.

```kotlin
plugins {
    id("com.android.library")
    id("com.ioc.di")
}
```

The graph is generated in Android application modules, in modules with the `application` plugin,
in Compose Desktop modules (`compose.desktop.application`), for Kotlin Multiplatform `jvm` targets
with `binaries.executable`, for iOS targets with a framework or an executable, and in unit tests of
every module.
Any other program has to ask for it:

```kotlin
ioc {
    graph.set(true)
}
```

## Use

The examples come from [prototype/](prototype): `:api` has interfaces, `:data` has
implementations, `:feature` and `:profile` use them, `:network` builds Retrofit, `:app` puts
them together.

### @Inject fields

A field is `lateinit var`. It is filled when the object is created, in an `Application` subclass
[at `onCreate`](#context-and-application), and on first read when it needs the
[context of its screen](#context-of-a-screen). There is nothing to call.

```kotlin
class ProfileScreen {
    @Inject
    lateinit var repo: UserRepo
}
```

### Implementations

A class needs no annotation. A request for an interface or an abstract class takes its only
implementation.

```kotlin
class UserRepoImpl(val db: Database) : UserRepo {
    override fun userName(): String {
        return db.userName()
    }
}
```

An implementation is a public or internal Kotlin class, together with every class around it, that
has a public or internal primary constructor and is not an inner, generic, value or enum class or
an `object`. It may inherit the requested type through any classes, also through Java classes and
libraries without the plugin. None is a compile error, which names a class that could not be used
and says why, and so are two: give all but one a qualifier, or return the one you want from a
[`@Dependency` function](#functions-and-properties). A decorator that implements the interface it
wraps, or a class that you only build by hand, counts too. Local and anonymous classes, annotation
classes and Java classes are not looked at.

Classes that Android creates are not implementations either: subclasses of `Context` (so also
`Activity`, `Service` and `Application`), `BroadcastReceiver`, `ContentProvider`, `View` and
`androidx.fragment.app.Fragment`.

A request for your own subclass of `Application`, `Activity`, `Service`, `BroadcastReceiver` or
`ContentProvider` is a compile error too: Android creates it, a second object would be an empty
one. Request `android.app.Application`, or return the object from a `@Dependency` function. A
parameter with a default value takes the default.

A request for any other class that is not abstract builds that class, also inside a private class, except
on iOS. With a qualifier it takes a
subclass that has it: `@Fast lateinit var player: Player` gets `@Fast class FastPlayer : Player()`.

### Constructor parameters across modules

The graph calls the primary constructor of a class and resolves
every parameter the same way. `Database` lives in `:data` and has no annotation:

```kotlin
class Database {
    fun userName(): String {
        return "user"
    }
}
```

### Default values

A parameter of a constructor or of a `@Dependency` function that has a default value gets it when
the graph has nothing for it. So a type that the graph does not support at all, such as a `String`,
a number, a function or a generic type, needs no provider:

```kotlin
class Greeting(private val repo: UserRepo, private val word: String = "Hello")
```

A provider, an implementation or a class that the graph can build wins over the default, in a test
a fake does. A qualified parameter takes the default when no provider and no implementation has
its qualifier. Only
"nothing found" falls back: several implementations, a missing dependency further down and a cycle
are still errors. A class that cannot be used, such as an `object`, counts as nothing, so
`val clock: Clock = SystemClock` works.

`index.txt` shows `Greeting.word -> default`, `Graph.kt` lists the parameters in a
`// default:` line. `SavedStateHandle`, routes and `Navigator` are never replaced by a default.

### Context and Application

On Android a request for `android.content.Context` without a qualifier gets the application, and
so does `android.app.Application`, in constructors, `@Dependency` parameters, `@Inject` fields and
`inject()`. There is nothing to set up:

```kotlin
class AppInfo(val context: Context)
```

A `@Dependency` function or property that returns `Context` wins, and a qualified `Context` needs
one. The application is found with `ActivityThread.currentApplication()`, a non-SDK interface of
the `unsupported` list, which apps may call. It needs no code in your `Application` and no
manifest entry. It is tested with Robolectric and compiled into an R8 release build. It returns nothing
while the `Application` is constructed and in `attachBaseContext`, and in a unit test without
Robolectric: there a request throws `IllegalStateException`. In Robolectric each test has its own
application, but a `@Singleton` object lives as long as the test JVM and keeps the first one.

So the `@Inject` fields of an `Application` subclass are not filled by its constructor but at the
start of `onCreate`, and a field that is read earlier, for example by
`workManagerConfiguration` from a `ContentProvider`, is filled by that read. Both take the same
object, also from two threads:

```kotlin
class MyApp : Application(), Configuration.Provider {
    @Inject
    lateinit var workers: AppWorkerFactory

    override val workManagerConfiguration: Configuration
        get() {
            return Configuration.Builder().setWorkerFactory(workers).build()
        }
}
```

### Context of a screen

`Context` is always the application. An object that needs the context of the screen it is created
for, for its theme, a dialog or a `LayoutInflater`, asks for it with `@ScreenContext`, on a
constructor or `@Dependency` parameter or on a field:

```kotlin
class ThemedDialogs(@ScreenContext val context: Context)

class ScreenContextActivity : FragmentActivity() {
    @Inject
    lateinit var dialogs: ThemedDialogs
}
```

The context comes from the object that the request starts at, down the whole chain of constructors
and `@Dependency` functions. The classes in between are not marked:

| Request in | The context |
|---|---|
| a field of an activity | the activity |
| a field of a fragment | `requireContext()` |
| a field of a `View` | the context of the view |
| `inject()` in a composable | `LocalContext.current` at that call, so a dialog has its own |

A field that needs a screen is created on first read, not in the constructor. Reading it in an
activity that is not attached yet, or in a fragment without a context, throws
`IllegalStateException`: read it in `onCreate`, `onAttach` or later. A fragment that is attached to
a new activity gets a new object. A view keeps the context that it was created with, also when you
move it into another window; a `MutableContextWrapper` with a new base gets a new object.
In a composable another `LocalContext`, as after a rotation, gives a new object.
`Lazy<ThemedDialogs>` takes the context at `value`. Fields that
need no screen are filled as before, a value set by hand wins.

The compiler checks the whole path, also through `Lazy`:

- a `@Singleton` class or function, or a ViewModel, on the path would keep the screen;
- a path that starts where there is no screen does not compile: an `Application`, a `Service`, a
  `BroadcastReceiver`, a `ContentProvider`, a class that you create yourself or an `object` with
  `@Inject` fields, a test class. An `@Inject` field of a class that the graph creates counts as
  such a start: take the object in the constructor.

A class that really needs the activity, to ask for a permission, `finish()` it or show a
`BiometricPrompt`, asks for `android.app.Activity` or an activity class of AndroidX
(`ComponentActivity`, `FragmentActivity`, `AppCompatActivity`), without any annotation. It gets the
activity of the same place: the activity itself, for a fragment or a view the one that its context
wraps, in a composable the one of `LocalContext`. Everything above holds for it too.

```kotlin
class Permissions(private val activity: ComponentActivity)
```

A type that the screen can never have does not compile: `FragmentActivity` in a plain
`ComponentActivity`, or in a fragment a type that is not related to `FragmentActivity`. What only
the running screen can tell, such as `AppCompatActivity` in a view, throws `IllegalStateException`,
and so does a place whose context has no activity. A subclass of your own is still
`is created by Android`.

A default value is not used for `@ScreenContext` or an activity: whether there is a screen depends on who asks,
and the same class would silently get `null` in some places.

In an activity, a fragment or a `View` the JVM field of every `@Inject` property is private,
also of one that needs no screen. Java code reads and sets it through the getter and the setter.

A module that calls `inject()` for something that needs a screen has to have
`androidx.compose.ui:ui` on its compile classpath, `LocalContext` comes from it.

A `@Dependency @ScreenContext` function or property that returns `Context` wins over the screen,
and then none of this applies. In a unit test without Robolectric a fake one gives the context.
A `@Dependency` without a qualifier that returns the requested activity class wins in the same way.

### Hidden modules

`:feature` depends only on `:api`. `:data` is an `implementation` dependency of `:wiring`,
so `:app` does not see it in its own code. The Gradle plugin still finds it, and `ProfileScreen`
gets `UserRepoImpl`.

```kotlin
// app/build.gradle.kts
dependencies {
    implementation(project(":feature"))
    implementation(project(":wiring"))
}

// wiring/build.gradle.kts
dependencies {
    implementation(project(":data"))
}
```

### @Singleton

Without it every injection gets a new object. With it there is one object per process,
created on first use.

```kotlin
@Singleton
class HeavyDatabase : ReportSource {
```

### Qualifiers

Use them to have several implementations of one type. Declare your own annotation:

```kotlin
@Qualifier
annotation class Online
```

Mark the implementation and the place that asks for it. A constructor parameter can be
marked the same way.

```kotlin
@Online
class OnlineUserRepo(val db: Database) : UserRepo {
    override fun userName(): String {
        return "Online: ${db.userName()}"
    }
}

class ProfileScreen {
    @Inject
    lateinit var repo: UserRepo

    @Inject
    @Online
    lateinit var online: UserRepo
}
```

Or use a name:

```kotlin
@Qualifier("cache")
class CacheUserRepo : UserRepo {
    override fun userName(): String {
        return "cached"
    }
}

class CacheScreen {
    @Inject
    @Qualifier("cache")
    lateinit var repo: UserRepo
}
```

A class with a qualifier only answers a request with that qualifier.
Annotation arguments are part of the key.

### Functions and properties

`@Dependency` goes only on a top-level function or property. You need one for what the graph
cannot find or build itself: an object of a third-party class, a setting, an `object`, or one of
several implementations. Its declared or inferred return type, exactly, plus its qualifier is what it provides.

The return type does not make a function a provider of its supertypes: `fun repo(): RealRepo` says
nothing about `Repo` by itself. What `Repo` gets is decided by the found classes, and when the only
implementation is `RealRepo`, a request for `Repo` resolves as a request for `RealRepo` with the
qualifier of that class does: `repo()` is called, so with `@Singleton` both get one object. With a
second implementation, or when `RealRepo` comes from a library that the graph does not search, the
function does not count for `Repo`: return `Repo` from it. The parameters of a function are resolved like
constructor parameters, with qualifiers and `Lazy`. From
[Network.kt](prototype/network/src/main/kotlin/com/example/network/Network.kt):

```kotlin
@Qualifier
annotation class BaseUrl

@Dependency
@Singleton
fun retrofit(@BaseUrl url: String): Retrofit {
    return Retrofit.Builder().baseUrl(url).build()
}

@Dependency
@Singleton
@Uploads
fun uploadRetrofit(@Uploads url: String): Retrofit {
    return Retrofit.Builder().baseUrl(url).build()
}
```

A function is called for every request, with `@Singleton` once per process. A property is read
for every request. A provider wins over a class with the same key and over building the class
by its constructor. Two providers with the same key are a compile error.
A type from `kotlin`, `java` or `javax`, such as `String` or `Int`, needs a qualifier. A function
that returns a `@Singleton` class has to be `@Singleton` too. When it returns an interface, the
compiler cannot see that the class behind it is a `@Singleton`: put `@Singleton` on the function.

The graph cannot see what a function creates itself. With `fun repo(): Repo = RealRepo()`, where
`RealRepo` injects something that needs `Repo`, the build passes and the stack overflows. A
function that returns a cached object may be reported as a cycle. In both cases request a
`Lazy` on one side.

### Settings per build type

Each build type compiles its own graph from its own sources. Put the value in the source set of
each variant, no config class and no extra annotation. `:app` has one such file in
`src/debug`, `src/staging` and `src/release`:

```kotlin
package com.example.app

import com.example.network.BaseUrl
import com.example.network.Uploads
import com.ioc.Dependency

@Dependency
@BaseUrl
val baseUrl = "https://debug.example.com/"

@Dependency
@Uploads
val uploadUrl = "https://uploads-debug.example.com/"
```

A build type without the value does not compile, the others do. A library module that has no
such build type needs `matchingFallbacks` as usual.

```kotlin
// app/build.gradle.kts
create("staging") {
    initWith(getByName("release"))
    matchingFallbacks.add("release")
}
```

### Lazy and breaking a cycle

`kotlin.Lazy<T>` creates the object on first access to `value`.

```kotlin
class LazyActivity : ComponentActivity() {
    @Inject
    lateinit var db: Lazy<ReportSource>
```

A dependency cycle is a compile error. A `Lazy` on one side breaks it:

```kotlin
@Singleton
class Player(val playlist: Playlist)

@Singleton
class Playlist(val player: Lazy<Player>)

class MusicScreen {
    @Inject
    lateinit var player: Player
}
```

Here `playlist.player.value` is the same `Player` because it is a singleton. Without
`@Singleton`, `value` is a new object. Never read a `Lazy` in a constructor or `init` block.

### ViewModel with SavedStateHandle

Write the class and a field. The factory is generated.

```kotlin
class ProfileViewModel(
    repo: UserRepo,
    @Offline offline: UserRepo,
    state: SavedStateHandle
) : ViewModel() {
    val name = repo.userName()
    val offlineName = offline.userName()
    val title: String? = state["title"]
}

class ProfileActivity : ComponentActivity() {
    @Inject
    lateinit var model: ProfileViewModel
}
```

A fragment is written the same way, `DialogFragment` and fields of a base fragment included.
From [DetailsFragment.kt](prototype/profile/src/main/kotlin/com/example/profile/DetailsFragment.kt):

```kotlin
class DetailsFragment : Fragment() {
    @Inject
    lateinit var model: DetailsViewModel
}
```

The field is filled on first access, so read it in `onCreate` or later. Each activity and each
fragment has its own instance. It stays through recreation and on the back stack and is cleared
when its owner is gone for good. A fragment instance that is removed and added again keeps its
cleared ViewModel, as with `by viewModels()`, so create a new fragment instead.

In a fragment that is not attached yet (a constructor, an `init` block, a field initializer) the
first access throws the `IllegalStateException` of androidx:
`Fragment DetailsFragment{...} (...) not attached to a context.` The same happens after the
fragment is detached, unless the field was read before: then it keeps that instance.

The module needs `androidx.lifecycle:lifecycle-viewmodel-savedstate` to use `SavedStateHandle`.
`SavedStateHandle` holds the intent extras of an activity or the `arguments` of a fragment.

There is no annotation for a ViewModel shared between fragments. The module of the fragment
declares an interface, the activity implements it with an `@Inject` field, and the fragment reads
it from there:

```kotlin
interface SharedHost {
    val shared: Shared
}

class HostActivity : FragmentActivity(), SharedHost {
    @Inject
    override lateinit var shared: Shared
}

// in the fragment
val shared = (requireActivity() as SharedHost).shared
```

### ViewModel in a View

A custom `View` gets a ViewModel of its own the same way, separate from the one of its screen and
from an equal view beside it.
From [PlayerView.kt](prototype/profile/src/main/kotlin/com/example/profile/PlayerView.kt):

```kotlin
class PlayerView(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {
    @Inject
    lateinit var model: PlayerViewModel

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        label.text = model.track
    }
}
```

Read the field in `onAttachedToWindow` or later, `onDetachedFromWindow` included: there it still
gives the instance the view used. The layout editor has no owner for the view, so return early
there with `if (isInEditMode)`.

A recreated view gets the same instance after rotation only if it has an `android:id` from
resources, is in the view tree of an activity or a fragment, is not inside a `RecyclerView` or an
`AdapterView`, has no other view of its class with the same resource ids (its own and its parents')
beside it, and is attached by the first layout of the recreated screen, whether it reads the field
then or not. Otherwise it gets a new one at its first read and the old one is cleared.

The first read of the field has to be on the main thread, else it throws
`IllegalStateException`; later reads can come from any thread.

| What happens | The ViewModel of the view |
|---|---|
| The view is removed, its fragment goes to the back stack, a list row scrolls away, a dialog is dismissed | cleared, `onCleared` once; attached again, the view gets a new one |
| The view moves to another container before the next main looper message | stays |
| The view moves to the views of another activity or fragment | cleared, the next read gives a new one |
| Rotation or another configuration change | kept or cleared by the rule above |
| The activity or the fragment is gone for good | cleared |

Inside one activity or fragment the view is told apart by its class and by the ids of itself and
its parents at the time of rotation, parents without a resource id are skipped. An id made by
`View.generateViewId()` is not a resource id, it differs after recreation.

"By the first layout" covers views built in `onCreate`, in `onCreateView` of a fragment added there
or restored by the `FragmentManager`, and by a message posted from `onCreate`. A view added later
(after a delay or loading data, from a `ViewStub` inflated later, in a page built after the first
layout) is too late. A ViewModel is still created only at the first read.

A list row loses its ViewModel when it scrolls away, keep what has to survive in the ViewModel of
the screen. Do not read the field in `onBindViewHolder`: the row may not be attached.

The owner is found in the view tree, else in the context of the view, so a view in a `Dialog` or a
`PopupWindow` of an activity works, without keeping through rotation. A view created with the
application context is not recognised as rotating. A value assigned to the field by hand is
returned as it is, the plugin does not clear it.

`SavedStateHandle` is not available here, it is a compile error.

### Jetpack Compose

A composable takes its dependencies as default values of `inject()`, a ViewModel with
[values from the screen](#values-from-the-screen) as the default value of a generated function.
There is no other wiring.

```kotlin
@Composable
fun ComposeScreen(
    model: CounterViewModel = inject(),
    repo: UserRepo = inject(),
    @Offline offline: UserRepo = inject(),
    report: Lazy<Report> = inject()
)

ComposeScreen()                    // everything comes from the graph
ComposeScreen(repo = HandRepo())   // a test or a preview passes its own
```

A class like `HandRepo` is an implementation too, although only your code creates it: give it a
qualifier, or make it private.

It works in a body too, also in the lambda of `setContent`: `val repo: UserRepo = inject()` or
`inject<UserRepo>()`. A qualifier goes on the parameter or the local variable, and `inject()`
has to be its whole value, as in `@Offline val repo by inject<Lazy<UserRepo>>()`. In a call like
`Screen(repo = inject())` the qualifier of the parameter of `Screen` is not used, put the value
into a qualified local first. The file has to import `com.ioc.inject`: the plugin finds the calls
by the import.

A module that uses the Compose compiler plugin gets `com.ioc:runtime-compose` from our Gradle
plugin, which also makes our compiler plugin run before the Compose one. Other modules get
nothing new. The Compose compiler plugin,
`org.jetbrains.kotlin:compose-compiler-gradle-plugin:2.5.0`, goes on the root `buildscript`
classpath.

```kotlin
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.ioc.di")
}
```

An ordinary dependency is remembered for the place of the call: it is the same object through
recomposition, and a new one after the activity is recreated. One that needs the
[screen](#context-of-a-screen) is also new for another `LocalContext`. `@Singleton` is one object. A
ViewModel comes from `LocalViewModelStoreOwner`: the same instance after recomposition and
rotation, cleared with its owner, with a `SavedStateHandle` from the owner's extras. The module
of the ViewModel needs `androidx.lifecycle:lifecycle-viewmodel-savedstate` for it.

#### Values from the screen

A ViewModel with data in its constructor gets a function of its own, `inject` and the name of the
class. The screen passes the data to it, the graph gives the rest. Nothing is annotated:

```kotlin
class PostDetailsViewModel(
    val postId: String,
    val tab: PostTab = PostTab.TEXT,
    private val state: SavedStateHandle,
    repository: PostRepository
) : ViewModel()

// written by the build
@Composable
fun injectPostDetailsViewModel(
    postId: String,
    tab: PostTab = PostTab.TEXT,
    key: String? = null
): PostDetailsViewModel
```

It has the types and names of the constructor and is in the package of the ViewModel, so
a screen calls it like any other function, and Kotlin checks the arguments. A nested `Outer.Model`
gets `injectOuterModel`. `key` is `viewModelKey` when a value is named `key`. A ViewModel without
data is taken with `inject()`.

| From the screen: the parameters of the function | From the graph |
|---|---|
| `String`, `CharSequence`, numbers, `Boolean`, `Char`, arrays, `Pair`, `Triple` | ordinary classes and interfaces |
| lists, sets and maps of `kotlin.collections` | `SavedStateHandle`, `Navigator`, routes |
| function types, `Duration`, the ranges of `kotlin.ranges` | a qualified parameter |
| enums, data classes and value classes of the build | a `@Singleton` class |
| type aliases of these | a type that a `@Dependency` returns, without a qualifier |

The build reads the sources, it does not resolve them, so:

- The module of the ViewModel applies `com.ioc.di` and the Compose compiler plugin. Without them
  there is no function.
- The ViewModel, its base classes and the enums, data and value classes it takes are Kotlin sources
  of the build: of this module, or of a module it depends on that applies `com.ioc.di`. A base class
  or a type of an external library, of a module without the plugin or of code generated into `build/`
  is not recognised. Such a base class gives no function, such a type is not a parameter of it.
- An abstract, sealed, inner, generic, private, `expect` or `actual` class gets no function, nor does
  a class with a private or protected constructor or a `vararg` parameter.
- When every value from the screen has a default, there is no function: `inject()` takes the
  defaults.
- A default is copied into the function when it is a literal, `null`, an empty collection such as
  `emptyList()`, or a constant or enum entry of a class of the build written with its class, as
  `PostTab.TEXT`. A parameter with any other default is left out of the function and keeps the
  default. With `inject()` an enum, data or value class parameter keeps its default too, unless a
  `@Dependency` or a qualifier gives it.
- A source directory under `build/` is not read. On the JVM and in Multiplatform, pass a directory
  that a task fills as the task, `kotlin.srcDir(generate)`, not as its path. On Android `exclude` of
  a source set is not applied.
- A `@Dependency` counts here when it is in those sources and has its type written or calls a
  constructor: `val title: Title = loadTitle()`, `fun title() = Title("Users")`. Otherwise the call
  of the function fails: `... is passed by injectModel(), but test.title returns test.Title too.`
- Two ViewModels of one package and source set with one function name get no function, and a call of
  it fails: `injectOuterModel() is not generated, test.Outer.Model and test.OuterModel would both get
  this name. Rename one of them.`
- The generated file itself needs no opt-in. A call needs the one that the ViewModel or its
  parameter types require.
- The function is written by the build. After a change of a constructor, build before the IDE shows
  the new one.

The values are used when the ViewModel is created. A later recomposition with other values gets
the same ViewModel, as usual in Android: there is one per owner, class and key.

The key is the named argument `key`, as of `viewModel()`, of `inject()` and of a generated function:

```kotlin
@Composable
fun NoteSheet(
    id: String,
    sheet: String,
    model: EditNoteViewModel = injectEditNoteViewModel(id, key = sheet)
)
```

Two keys give two ViewModels, each with its own `SavedStateHandle`, and the same key after a
recreation finds the saved one. A key is only for a ViewModel. Pass one when several owners share
their `CreationExtras`, such as an own `ViewModelStoreOwner` for every sheet that delegates them
to the activity: without a key the new ViewModel gets the `SavedStateHandle` of the previous one.

A preview has no application behind it, so pass values there. `inject()` still works in a preview
or a snapshot test when the object can be created, for example by a graph with fakes. When it
cannot, the call throws
`inject() does not work in a preview: ComposeScreen.repo. Pass the value as an argument.`
with the original error as the cause. Without an owner a ViewModel throws
`No ViewModelStoreOwner for the ViewModel of ComposeScreen.model. Call it inside setContent or provide LocalViewModelStoreOwner.`

The sample is [ComposeScreen.kt](prototype/compose/src/main/kotlin/com/example/compose/ComposeScreen.kt),
in the [catalog](#sample-catalog) it is "inject() in a composable", its test is
[ComposeScreenTest.kt](prototype/app/src/test/kotlin/com/example/app/ComposeScreenTest.kt).

### Navigation between Compose screens

A route is a class, a screen is a composable with `@Screen`, the app makes one call. It is built
on [Navigation 3](https://developer.android.com/guide/navigation/navigation-3). There is no back
stack, `NavDisplay`, serializer registration or ViewModel factory to write.

```kotlin
@Serializable
data class UserDetails(val userId: String) : Route

class UserDetailsViewModel(route: UserDetails, repo: UserRepo) : ViewModel()

@Screen
@Composable
fun UserDetailsScreen(
    route: UserDetails,
    model: UserDetailsViewModel = inject(),
    navigator: Navigator = inject()
)

setContent { AppNavigation(start = UserList) }
```

Navigation is a separate artifact. Add it to every module that declares a route or a screen or
calls `AppNavigation`. `api` for the module with the routes, other modules get it through that one:

```kotlin
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.ioc.di")
}

dependencies {
    api("com.ioc:runtime-navigation:2.0")
}
```

The serialization Gradle plugin, `org.jetbrains.kotlin:kotlin-serialization`, goes on the root
`buildscript` classpath. A module with screens applies the Compose compiler plugin and
`com.ioc.di`. A module with routes applies `com.ioc.di` too, else a route without a screen is
not found at compile time.

- A route is a public or internal class or object without type parameters, not an enum.
- A screen is a public or internal top-level `@Composable` function. It opens the route class of
  its route parameter. Without one, name the class: `@Screen(Home::class)`. Every other
  parameter needs a default value. Each route has exactly one screen.
- A screen may be in a module that the app does not see, the graph finds it.
- `Navigator` comes from `inject()` in a composable and from the constructor of a ViewModel:
  `open(route)`, `back()`, `replace(route)` and `reset(route)`, which leaves only that route.
  `back()` on the last screen does nothing, the system back leaves the app.
- A ViewModel gets the route of its screen, whole, by its type, in its constructor.
- Every entry of the stack has its own ViewModel and saved state, two equal routes too. The
  ViewModel stays through rotation and is cleared once, when its entry leaves the stack.
- The stack, the routes and `rememberSaveable` state survive rotation and process death.
- A screen is an ordinary function: a test or a preview calls it with its own arguments.
  `AppNavigation` also works in a unit test, with the screens of the test graph. A `@Screen` in
  test sources replaces the main screen of the same route, and a route without a screen is not
  an error there, opening it throws.
- `start` is used only when the stack is created, a restored stack wins. A saved stack that
  cannot be read, after an app update renamed, removed or changed a route, starts over at `start`
  with a warning in the log, tag `ioc`.
- `Navigator` works on the main thread only, else it throws
  `Navigator works on the main thread only.` The `Navigator` of a screen ignores `back()` and
  `replace()` while its screen is not on top, so a late or double call does not pop another one.
  `open()` and `reset()` always work.
- Every call of `AppNavigation()` has its own stack. A call that leaves the composition clears
  its ViewModels, its routes stay saved until the owner (activity or fragment) ends.
- In a fragment give the `ComposeView` the strategy
  `ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed`, else the ViewModels of the
  screens are cleared on rotation and when the fragment goes to the back stack (`replace` with
  `addToBackStack`). The activity has to call `setContentView`.

#### Arguments of a route in a ViewModel

`navigator.open(PostDetails("1"))` opens the screen, the screen gets the route and passes its fields
to the [generated function](#values-from-the-screen):

```kotlin
@Serializable
data class PostDetails(val postId: String, val tab: PostTab = PostTab.TEXT) : Route

@Screen
@Composable
fun PostDetailsScreen(
    route: PostDetails,
    model: PostDetailsViewModel = injectPostDetailsViewModel(route.postId, route.tab)
)
```

The ViewModel does not know the navigation and works on a screen without a route too. The other way
is to take the whole route by its type, then plain `inject()` is enough:

```kotlin
class PostViewModel(val route: PostDetails, repository: PostRepository) : ViewModel()

@Screen
@Composable
fun PostDetailsScreen(route: PostDetails, model: PostViewModel = inject())
```

Both ViewModels survive rotation, and after process death a new one gets the arguments of the
restored route. The sample is [posts](prototype/posts), in the [catalog](#sample-catalog) it is
"ViewModel with arguments". The test of both ways is
[RouteArgumentsTest.kt](prototype/app/src/test/kotlin/com/example/app/RouteArgumentsTest.kt).

Deep links, tabs, dialogs, results between screens and custom animations are not supported yet.

The sample is in [routes](prototype/routes), [users](prototype/users) and
[details](prototype/details), in the [catalog](#sample-catalog) it is "Navigation with @Screen", its test is
[NavigationActivityTest.kt](prototype/app/src/test/kotlin/com/example/app/NavigationActivityTest.kt).

### Compose Multiplatform

`inject()`, ViewModels, `SavedStateHandle`, `@Screen` and `AppNavigation` work from `commonMain`
on Android, iOS and desktop. The code is the one of [Jetpack Compose](#jetpack-compose) and
[Navigation](#navigation-between-compose-screens) above.

```kotlin
// commonMain
interface UserRepo {
    fun name(): String
}

class LocalUserRepo : UserRepo {
    override fun name(): String {
        return "Alice"
    }
}

@Serializable
data object Profile : Route

class ProfileViewModel(private val repo: UserRepo, private val state: SavedStateHandle) : ViewModel() {
    val name = repo.name()
}

@Screen
@Composable
fun ProfileScreen(route: Profile, model: ProfileViewModel = inject()) {
    BasicText(model.name)
}

@Composable
fun App() {
    AppNavigation(start = Profile)
}
```

A shared module with screens:

```kotlin
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.ioc.di")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api("com.ioc:runtime-navigation:2.0")
            api("org.jetbrains.compose.foundation:foundation:1.13.0")
            api("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-savedstate:2.11.0")
        }
    }
}
```

The plugins `org.jetbrains.compose:compose-gradle-plugin:1.13.0`,
`org.jetbrains.kotlin:compose-compiler-gradle-plugin:2.5.0` and
`org.jetbrains.kotlin:kotlin-serialization:2.5.0` go on the root `buildscript` classpath.
`com.ioc:runtime-compose` is added by our plugin. The last two dependencies are yours: take
what your screens use.

| Program | Who has the graph | What to write |
|---|---|---|
| Android | the app module | nothing in Gradle; `setContent { App() }` in an activity |
| Compose Desktop (`compose.desktop.application`) | that module | nothing in Gradle; `Window { App() }` |
| iOS | the module with `binaries.framework` | nothing in Gradle; return `ComposeUIViewController { App() }` to Swift |

Swift export needs `swiftExport { moduleName.set("…") }` for the graph.

`AppNavigation()` may be called in a shared module that has no graph, the graph of the program
opens the screens. In a JVM or Android module that is not multiplatform it is still a compile
error there.

iOS needs `CADisableMinimumFrameDurationOnPhone` set to `true` in `Info.plist`, Compose throws
without it. Androidx Compose 1.13 needs `compileSdk` 37.1 in Android modules.

A ViewModel lives in the `ViewModelStoreOwner` that Compose Multiplatform gives each window and
view controller, and a screen of `AppNavigation` has its own. On iOS Compose 1.13.0 does not
restore saved state after the system has killed the app.

The sample is [kmp-shared](prototype/kmp-shared) with the second screen in
[cmp-details](prototype/cmp-details). It runs in the [catalog](#sample-catalog) as "Compose Multiplatform", in
[kmp-desktop](prototype/kmp-desktop) (`./gradlew :kmp-desktop:run`) and in
[kmp-ios](prototype/kmp-ios).

### Kotlin Multiplatform

The code is the same as above. The interface and the class that asks for it go to `commonMain`,
each platform has its own implementation. There is nothing to initialize, neither
in Kotlin nor in Swift.

```kotlin
// commonMain
class Greeting {
    @Inject
    private lateinit var device: DeviceName
}

// androidMain
class AndroidDeviceName : DeviceName

// iosMain
class IosDeviceName : DeviceName
```

A shared module applies `com.ioc.di` beside the Kotlin plugins, the runtime is added to
`commonMain` by itself:

```kotlin
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("com.ioc.di")
}

kotlin {
    android {
        namespace = "com.example.kmp.shared"
        compileSdk = 37
        minSdk = 24
        withHostTest {}
    }
    jvm()
    listOf(iosArm64(), iosSimulatorArm64()).forEach {
        it.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }
}
```

Each program builds its own graph from its own dependencies, so a missing implementation is a
compile error of that platform:

| Program | What to write |
|---|---|
| Android app | nothing, the application module has the graph |
| Desktop with the `application` plugin or `jvm { binaries { executable { } } }` | nothing |
| Compose Desktop (`compose.desktop.application`) | nothing |
| Any other desktop or server program | `ioc { graph.set(true) }` in its module |
| iOS framework or executable | nothing |
| iOS by Swift export | nothing, with `swiftExport { moduleName.set("…") }` |

`ioc { graph }` does not reach the Android target of a shared module, the Android app has its own
graph. It does cover the other targets of the module. An iOS target without `binaries` gets no
graph, also with `graph.set(true)` for the desktop.

A module with `binaries.framework` or `binaries.executable` counts as a program on iOS. If it is
only a part of another program, for example a feature module with its own framework, and its
implementations live elsewhere, it fails with `No implementation of`. Turn its graph off:

```kotlin
ioc {
    graph.set(false)
}
```

A framework can depend on a module that builds a framework of its own. In the final framework its
own graph wins: one instance of each `@Singleton`, and the implementations that it chose.

A fake in `commonTest` works on every platform. On iOS the plugin calls no `Graph`: the module
with the graph registers its functions when the program starts, through an eagerly initialized
property, and a field asks the registry by the same key. JVM and Android call `Graph` directly.
Kotlin/Native starts other threads without waiting for that property, so a field read from one of
them waits until the functions are registered, up to 5 seconds in a program that has no graph.

On iOS a ViewModel field is a compile error, a ViewModel comes from `inject()` there. The sample
is [kmp-shared](prototype/kmp-shared) with the hidden
[kmp-data](prototype/kmp-data), used by [kmp-desktop](prototype/kmp-desktop),
[kmp-ios](prototype/kmp-ios) and by "Kotlin Multiplatform" in the [catalog](#sample-catalog). From `prototype/`:

```bash
./gradlew :kmp-desktop:run
./gradlew :kmp-shared:jvmTest :kmp-shared:testAndroidHostTest
./gradlew :kmp-shared:iosSimulatorArm64Test -PiosDevice=<simulator UDID>
```

The simulator has to be booted. The iOS app is `kmp-ios/KmpSample.xcodeproj`, its build runs
Gradle for the framework.

### Fakes in tests

Any named class in test sources that implements a requested type becomes the fake for the whole
module: it replaces the implementation from main code that has the same type and qualifier. The
`testFixtures` of a module with the plugin are test sources too, so modules can share fake
classes, `@Dependency` declarations and screens. A second fake of the same kind in the tests makes
two. Each module's unit tests have their own graph, so a feature test does not need `:app` or
`:data`.

```kotlin
// feature/src/test/kotlin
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

That is true for a spy written for one test too: two such classes are a compile error. Make a
helper that must not replace anything private or anonymous, or give it a qualifier. A subclass of
an open class in test sources replaces that class as well, when both are in test sources they are
two, and the error says that these classes compete to be the fake. A public or internal `object` that implements a requested type, or a class there that cannot
be built, is a compile error: change it, or return it from a `@Dependency` function or property.

A fake can also be a function or a property, and it can replace a provider or a class. It wins
over a fake class with the same type and qualifier, also when it comes from `testFixtures`. A
provider from main code still wins over a class from main code.
[FakeAddress.kt](prototype/network/src/test/kotlin/com/example/network/FakeAddress.kt) points
Retrofit to `MockWebServer`:

```kotlin
val server = MockWebServer().apply { start() }

@Dependency
@BaseUrl
val serverUrl: String
    get() = server.url("/").toString()
```

A test class can have `@Inject` fields too:

```kotlin
class ProfileViewModelTest {
    @Inject
    lateinit var model: ProfileViewModel
```

In a test graph a missing implementation is not a compile error. The code that needs it
throws `IllegalStateException` with the same text when it runs.

## Sample catalog

The Android app in [prototype/app](prototype/app) is a list of examples, "DI examples" in the
launcher. From `prototype/`, with a device connected:

```bash
./gradlew :app:installDebug
```

Each example says what to look at, shows the result with buttons to try it, its source files and
its part of `index.txt` and `Graph.kt`. A number such as `Draft #2` stands for one object: the
same number is the same object. "Events" lists which objects of the example were created or
cleared since it was opened. "Code" leaves out the package and the imports. The source files and
the graph are packaged by the build, `CatalogAssets` in
[app/build.gradle.kts](prototype/app/build.gradle.kts), so they are always those of this app.

| Topic | Example | What it shows |
|---|---|---|
| Basics | Interface and implementation | the only implementation, from a hidden module |
| | Chain of constructors | parameters are created down to the last one |
| | @Singleton | one object, or a new one for each request |
| | Qualifiers | `@Online`, `@Offline`, `@Qualifier("cache")` |
| | Default values | a parameter that nothing provides |
| | @Dependency providers | a function, a `@Singleton` function, a property |
| Android | Application context | `Context` without setup, a field of the `Application` |
| | Screen context | an activity, a fragment, a view, a composable, a second screen |
| | Lazy | a slow object created at its first use |
| | Cycle through Lazy | two objects that need each other |
| ViewModel | ViewModel in an activity | rotation and `SavedStateHandle` |
| | ViewModel in a fragment | an own one and one shared with the activity |
| | ViewModel in a View | an own one for each view |
| Compose | inject() in a composable | dependencies as default values |
| | ViewModel with a value and a key | a generated function with a `key`, twice on one screen |
| | Navigation with @Screen | routes, screens and their ViewModels |
| | ViewModel with arguments | the fields of a route passed to a generated function |
| Setup | Retrofit and build types | addresses of debug, staging and release |
| Multiplatform | Kotlin Multiplatform | common code with the Android implementation |
| | Compose Multiplatform | common screens with navigation |

The list is [Example.kt](prototype/app/src/main/kotlin/com/example/app/Example.kt), each example is
an activity of its own. UI tests find the rows by `catalog.<example>` and the elements by
`example.<example>.<element>`, which are also resource ids. The buttons among the Android
views in `screen`, `fragment` and `view` have resource ids, such as `details_remove`; the texts of
fragments and player views have none. The common screens of `cmp` have the tags
`profile.<element>` and `user.<element>`.

## Compile errors

For `inject()` the place is the function and the parameter or variable, `Screen.show.inject()`
when the value is not stored, a generated function is named instead of `inject()`. `inject()` outside
a composable is the error of the Compose compiler. A mistake in one declaration is reported by its module. The graph is checked when a module
with a graph is compiled. The errors have no file or line, the text names the place. Examples, with classes from a package `test`:

```text
No implementation of test.Repo. Requested by Screen.repo -> Service.repo. Add a class that implements it in a module with the com.ioc.di plugin.
No implementation of @Offline test.Repo. Requested by Screen.repo. Implementations with other qualifiers: @Online test.OnlineRepo, test.DefaultRepo.
Several implementations of test.Repo: test.First, test.Second. Requested by Screen.repo. Give all but one a qualifier.
Several implementations of test.Repo: test.FakeRepo, test.SpyRepo. Requested by Screen.repo. These classes of the test sources compete to be the fake. Make the helpers private or anonymous, or give all but one a qualifier.
No implementation of test.Player. Requested by Screen.player. test.SilentPlayer is an object. Make it a class or return it from a @Dependency property or function of type test.Player.
No implementation of test.Player. Requested by Screen.player. test.VideoPlayer has no public or internal primary constructor. Change it or return an implementation from a @Dependency property or function of type test.Player.
No implementation of @Activity android.content.Context. Requested by Screen.context. Add a @Dependency @Activity function or property that returns it.
@Inject in test.App needs to override onCreate(), a superclass made it final.
test.ThemedDialogs needs the context of a screen, but the @Singleton class test.Router keeps it. Requested by Screen.router -> Router.dialogs -> ThemedDialogs.context. Remove @Singleton or request it outside of test.Router.
test.ThemedDialogs needs the context of a screen, but the ViewModel test.Model keeps it. Requested by Screen.model -> Model.dialogs -> ThemedDialogs.context. Request it in the screen and pass what the ViewModel needs to a function of it.
test.ThemedDialogs needs the context of a screen, but test.Place is not an activity, a fragment or a View. Requested by Place.presenter -> Presenter.dialogs -> ThemedDialogs.context. Request it in an activity, a fragment, a View or with inject().
test.Gate needs androidx.fragment.app.FragmentActivity, but test.Screen is not one. Requested by Screen.gate -> Gate.activity. Extend androidx.fragment.app.FragmentActivity or request android.app.Activity.
test.Gate needs android.app.ListActivity, but the activity of the fragment test.Screen is androidx.fragment.app.FragmentActivity, never android.app.ListActivity. Requested by Screen.gate -> Gate.activity. Request androidx.fragment.app.FragmentActivity or android.app.Activity.
@ScreenContext needs the type android.content.Context, not test.Theme. Requested by Screen.theme.
test.ThemedDialogs needs the context of a screen, but the module of Show.dialogs has no androidx.compose.ui:ui to take it from. Requested by Show.dialogs -> ThemedDialogs.context. Add androidx.compose.ui:ui to that module.
test.FakePlayer is an object, it is not taken as an implementation of test.Player. Requested by Screen.player. Make it a class or return it from a @Dependency property or function of type test.Player.
Dependency cycle: test.First -> test.Second -> test.First. Requested by Screen.first -> First.second -> Second.first. Use Lazy<...> on one of these dependencies to break the cycle.
Cannot build kotlin.String. Requested by Screen.api -> Api.url.
No implementation of @Url kotlin.String. Requested by Screen.url. Add a @Dependency @Url function or property that returns it.
Several implementations of test.Client: test.client() in FirstKt, test.client() in SecondKt. Requested by Screen.client. Give all but one a qualifier.
The test file Test.kt hides the file of test.u(), both are the class test.TestKt. Rename the test file.
@Dependency test.client() returns the @Singleton class test.Client, put @Singleton on the function.
@Dependency test.client returns the @Singleton class test.Client from a getter, use a @Singleton function instead.
@Dependency does not support the context parameter of test.url().
test.Config.url() has @Singleton, only a class or a top-level @Dependency function can have it.
url() has the qualifier @Url, a function can have it only as a top-level @Dependency.
@Singleton needs a concrete class, test.Repo is not one.
@Inject needs a lateinit var in a class: database.
@Inject is not supported in the local class Screen.
Several qualifiers on Screen.repo: @Offline, @Online.
Qualifier test.Offline needs BINARY or RUNTIME retention, SOURCE is lost in other modules.
Several implementations of @Url kotlin.String: test.first(), test.second. Requested by Screen.url. Give all but one another qualifier.
Dependency cycle: test.first() -> test.second() -> test.first(). Requested by Screen.first -> first.second -> second.first. Use Lazy<...> on one of these dependencies to break the cycle.
@Dependency test.url() returns kotlin.String, it needs a qualifier.
@Dependency needs a public or internal declaration, test.url() is private.
@Dependency needs a top-level function or property, test.Config.url() is a member.
@Dependency needs a top-level function or property, url() is local.
@Dependency does not support the suspend function test.url().
@Dependency does not support the extension test.url().
@Dependency does not support the generic function test.url().
@Dependency does not support the vararg parameter parts of test.url().
@Dependency needs a non-null return type, test.url() returns kotlin.String?.
@Dependency needs a value to provide, test.url() returns kotlin.Unit.
@Dependency does not support the type of test.names(): kotlin.collections.List<kotlin.String>.
@Dependency cannot provide a ViewModel, test.model() returns test.Model. The graph creates it for its screen.
@Dependency cannot provide SavedStateHandle, test.state() returns it. Take it in a ViewModel constructor.
@Dependency cannot provide Lazy<T>, test.url() returns it. Return the value itself and request Lazy<T>.
test.url() has the qualifier @Url, a qualifier needs @Dependency.
test.url() has @Singleton, it needs @Dependency.
Several qualifiers on test.url(): @Other, @Url.
The default of test.Kind.type is lost in other modules. Remove it and pass the value explicitly.
Cannot inject the ViewModel test.Model into Screen.model: test.Screen is not a ViewModelStoreOwner, such as ComponentActivity.
SavedStateHandle is not available in the ViewModel of a View: test.Model. Requested by Player.model -> Model.state. Pass the data from the View or move the ViewModel to an activity or a fragment.
A ViewModel cannot be a constructor parameter: test.Model. Requested by Screen.service -> Service.model. Inject it into a field of a ViewModelStoreOwner or a View.
A ViewModel needs a ViewModelStoreOwner: test.Model. Requested by Screen.service -> Service.model.
test.Presenter is implemented by the ViewModel test.Model. Requested by Screen.presenter. Inject the ViewModel by its class.
@Singleton is not allowed on the ViewModel test.Model, it lives as long as its screen.
SavedStateHandle is only available in a ViewModel constructor. Requested by Screen.state.
kotlin.Lazy<kotlin.String> is not supported, Lazy<T> needs a class that the graph creates. Requested by Screen.url.
Lazy<T> does not support the ViewModel test.Model. Requested by Screen.model. A ViewModel field is already filled on first access.
Lazy<T> does not support SavedStateHandle. Requested by Screen.model -> Model.state. Take it in a ViewModel constructor.
No implementation of test.Repo. Requested by ProfileScreen.repo -> Service.repo. Add a class that implements it in a module with the com.ioc.di plugin.
inject() needs a known type, ProfileScreen.value has the type parameter T.
inject() does not support the type of ProfileScreen.names.
ProfileScreen.repo calls inject() without import com.ioc.inject, the graph finds the call by the import.
ProfileScreen.repo has the qualifier @Offline, but inject() is not its whole value. Set a qualified variable to inject() itself.
inject() in ProfileScreen was already changed by the Compose compiler plugin, com.ioc.di has to run first. Keep -Xcompiler-plugin-order=com.ioc.di>androidx.compose.compiler.plugins.kotlin in the compiler arguments.
No screen for the route test.Home. Add a @Screen function for it.
Several screens for the route test.Home: test.First(), test.Second().
The ViewModel test.Model asks for the route test.Other, but the screen test.HomeScreen() opens test.Home. Requested by HomeScreen.model -> Model.route.
The ViewModel test.Model asks for the route test.Home, only a screen has it. Requested by Activity.model -> Model.route. Get it with inject() in a screen.
The ViewModel test.Model asks for a Navigator, only a screen has it. Requested by Activity.model -> Model.navigator. Get it with inject() in a screen.
The route test.Home is only available in a ViewModel constructor of its screen. Requested by Title.route.
Navigator is only available in a composable and in a ViewModel constructor. Requested by HomeScreen.flow -> Flow.navigator.
@Screen needs a @Composable function, test.Plain() is not one.
@Screen needs a public or internal function, test.Hidden() is private.
@Screen needs a top-level function, test.Screens.Member() is not one.
@Screen does not support the extension, context or generic function test.Extension().
test.Nothing() has no route. Add a parameter of its route class or name the class in @Screen.
test.Abstract() needs a route class or object, com.ioc.Route is abstract.
test.Extra() has the parameter title, which is neither its route nor has a default value. Give it a default value, such as inject().
The route test.Details is not @Serializable, the back stack cannot be saved. Add @Serializable to it.
The route test.Home has no serializer. Apply the org.jetbrains.kotlin.plugin.serialization Gradle plugin to its module.
test.HiddenScreen() needs a public or internal route, test.Hidden is private.
test.TabScreen() needs a route class or object, test.Tab is an enum.
The route test.Tab is an enum, a route needs a class or object.
The route test.Page is generic, a route cannot have type parameters.
Lazy<T> does not support Navigator. Requested by HomeScreen.navigator. Take it without Lazy.
AppNavigation() is called in App, but this module has no graph. Call it in the module that has the graph, usually the app, or set ioc { graph.set(true) }.
Cannot inject the ViewModel test.Model into Screen.model. ViewModel fields work only on Android and the JVM so far.
Cannot build kotlin.String. Requested by Screen.model -> Model.id. Pass the value to injectModel(...).
No implementation of test.Mode. Requested by Screen.model -> Model.mode. Add a class that implements it in a module with the com.ioc.di plugin. Or pass the value to injectModel(...).
Cannot build kotlin.String. Requested by Screen.model -> Model.id. No injectModel(...) passes it. The function is generated if the module of test.Model uses Compose, for a Kotlin primitive, String, collection, range, Duration or function, and for an enum, data or value class of a module of the project with the com.ioc.di plugin.
Model.filter is the data class test.Filter, the generated function cannot take it. Requested by Screen.injectModel -> Model.filter. It takes an enum, data or value class only from Kotlin sources of the project's modules with the com.ioc.di plugin. Declare it there, or return it from a @Dependency function or property.
Screen calls injectModel(), but the graph did not find the call. Import injectModel by its name.
Argument type mismatch: actual type is 'String', but 'PassKeyByName' was expected.
inject() takes a key only for a ViewModel, test.Repo is not one. Requested by Screen.repo. Remove the key.
Cannot build test.App, it is created by Android. Requested by Screen.app. Request android.app.Application or add a @Dependency function or property that returns test.App.
test.FakeModel replaces test.Model and does not take the values of injectModel(). Requested by Screen.injectModel. Give it the same parameters: id.
```

The `PassKeyByName` error is Kotlin's, for a value passed to `inject()`: only
[a generated function](#values-from-the-screen) takes values, and `inject()` takes `key` by name.

A multiplatform program without a graph is found only when it runs. On iOS every request says
so, on the JVM `inject()` and `AppNavigation()` do:

```text
Cannot build test.Repo, this program has no graph. Requested by Screen.repo. Set ioc { graph.set(true) } in the module that builds the framework or executable.
Cannot build the screens of AppNavigation, this program has no graph. Requested by App. Set ioc { graph.set(true) } in the module that builds the framework or executable.
```

On the JVM an `@Inject` field is not explained: it throws
`NoClassDefFoundError: com/ioc/generated/Graph`.

Navigation can throw `IllegalStateException` when the app runs. The first three come from a
`Navigator` or a route asked for outside `AppNavigation`, the last one from a route without a
screen, which a test graph allows:

```text
No Navigator for HomeScreen.navigator. inject() of a Navigator works inside AppNavigation, pass it as an argument in a preview or a test.
The route test.Home is only available inside its screen.
Navigator is only available inside AppNavigation.
No screen for the route test.Home.
```

In a preview of a module without a graph `AppNavigation` cannot show anything, preview a screen:

```text
AppNavigation() does not work in a preview: App. Preview one of its screens instead.
```

A unit test without Robolectric that needs a `Context` throws `IllegalStateException`:

```text
Cannot build android.content.Context, there is no Android application. In an app, read it in Application.onCreate or later. In a unit test, run the test with Robolectric or add a @Dependency function or property that returns it to the test sources.
```

A request that needs a screen can throw `IllegalStateException` when the app runs:

```text
Cannot read ThemedFragment.dialogs, it needs a screen and there is none: the activity or the fragment is not attached. Read it in onCreate or onAttach and later.
Cannot get androidx.appcompat.app.AppCompatActivity, the activity of this screen is com.example.app.HostActivity.
```

When the app runs, a ViewModel of a view can throw `IllegalStateException`:

```text
Cannot read the ViewModel com.example.app.RowModel of com.example.app.RowView, the view is not attached to a window. Read it in onAttachedToWindow or later.
Cannot read the ViewModel com.example.app.RowModel of com.example.app.RowView, the view has left its window and the ViewModel is cleared. Stop late callbacks in onDetachedFromWindow.
The first read of the ViewModel com.example.app.RowModel of com.example.app.RowView must be on the main thread.
No ViewModelStoreOwner for the ViewModel com.example.app.RowModel of com.example.app.RowView. Put the view into an activity or a fragment, or create it with the context of one.
```

## Look at the result

A compilation with a graph prints one line when it runs. It is not printed when the task is
up to date.

```text
ioc :app debug: <n> injections, <m> objects -> app/build/ioc/debug/Graph.kt
```

In `build/ioc/<compilation>/` of that module (`main`, `debug`, `test`, `debugUnitTest`, ...), in
Kotlin Multiplatform modules in `build/ioc/<target>/<compilation>/`:

- `Graph.kt`: the graph as readable Kotlin. It is for reading, it is not compiled.
- `index.txt`: who gets what, from which package, and unused `@Dependency` functions and
  properties.
- `summary.txt`: the counts.

`--info` also prints `index.txt` to the build log.

## Compared with other DI frameworks

[benchmarks/](benchmarks) generates one Android app, writes it once per framework the way the docs
of that framework recommend, and measures it. The table below shows the medians for the `medium`
project: 30 Gradle modules, 600 injectable classes, 10 screens, a longest chain of 15 classes.
"None" is the same app wired by hand. All numbers, with their spread and two other sizes, are in
[RESULTS.md](benchmarks/RESULTS.md). `ioc` is version 2.0, Koin Annotations uses
the beta 1.3.0-Beta1 of its compiler plugin.

| | None | ioc | Dagger | Hilt | Koin | Koin Annotations | Metro | kotlin-inject |
|---|---|---|---|---|---|---|---|---|
| Added or changed lines per class | 1.08 | 0.70 | 2.08 | 2.02 | 1.17 | 1.42 | 1.96 | 2.00 |
| Clean build, s | 3.7 | 3.8 | 8.3 | 9.2 | 3.7 | 3.5 | 5.1 | 4.8 |
| Build after a new constructor parameter, s | 1.1 | 1.2 | 2.5 | 2.5 | 0.8 | 1.0 | 1.5 | 1.4 |
| Build after a new public class, s | 0.6 | 0.8 | 0.8 | 0.9 | 0.7 | 1.0 | 0.9 | 1.1 |
| Build after a new class that a use case of a screen takes, s | 1.2 | 1.7 | 2.3 | 2.6 | 0.8 | 1.0 | 1.3 | 1.5 |
| Start-up steps that contain DI, difference to none, ms | - | -0.4 | -0.2 | +0.4 | +6.2 | +7.7 | +0.9 | +0.4 |
| Release APK, difference to none, KB | - | +0 | +1 | +7 | +499 | +483 | +22 | +0 |
| Its dex files, difference to none, KB | - | +7 | -0.4 | +6 | +308 | +294 | +43 | +7 |
| Missing binding is found | compile | compile | compile | compile | run time, or a `verify()` test | compile | compile | compile |
| Second implementation is found | n/a | compile | compile | compile | not detected | not detected | compile | compile |

The start-up steps also hold work of Android, on this phone they take about 25 ms without DI, so the
table shows the difference. Less than 1 ms is within the spread. With None, Dagger and kotlin-inject
one step is left out: they take the factory of the ViewModel from the graph while Compose runs. The
code in an APK grows in steps of 16 KB, small differences show only in the dex files.

What `ioc` does well here:

- It needs the least code: implementations and constructors are found without an annotation.
- A clean build takes about as long as without DI, as with both Koin variants. With Dagger and Hilt
  it takes more than twice as long.
- It adds nothing measurable to a cold start: 146 ms, without DI 145 ms, with Dagger 147 ms.
- Every mistake that was tried is a compile error, as with Dagger, Hilt, Metro and kotlin-inject.

What it pays:

- An incremental build takes about 0.1 to 0.3 s longer than without DI in most cases. It is about
  0.5 s with 600 classes after a change in a ViewModel that takes data from the screen or in a class
  that its constructor names: the function of the ViewModel is generated again. With 3000 classes
  a change of a constructor is faster than with wiring by hand.
- The wiring is not visible in a class, look into [the generated report](#look-at-the-result).

The classes of the generated app have almost no code, so DI weighs more in it than in a real one.
Compare the differences to "None", not the ratios. The builds of "None" and `ioc` were measured again
one to three days after the others, while other programs used the machine from time to time. The
clean build of "None" was between 3.1 and 3.7 s in different sessions, so differences of that size
to the other frameworks say nothing. Start-up was measured shortly before the `injectXxx` functions
were added, on one phone, an ASUS ROG Phone 7 with Android 15, 30 cold starts per variant, with the
apps as the system installs them and not fully compiled ahead of time.
[benchmarks/README.md](benchmarks/README.md) says how it is measured and where it can be unfair.

## Limitations

- Never read a `Lazy` in a constructor or `init` block. Inside a cycle of `@Singleton` classes
  it throws `IllegalStateException`:
  `test.Player is requested while it is being created. Do not read its Lazy in a constructor or init block.`
  Without `@Singleton` it overflows the stack. Two threads that enter such a broken singleton
  pair from opposite ends may block each other.
- A ViewModel field is tested in a `ComponentActivity`, a `Fragment` and a `View`. The compiler
  accepts any `ViewModelStoreOwner`.
- Every file that calls `inject()` or a generated function is recompiled by each incremental build of its module, as
  files with `@Inject` and `@Dependency` are.
- Compose is tested on Android, on desktop and on the iOS simulator.
- On desktop `Navigator` does not check the thread it is called on. Call it on the UI thread.
- A `ViewModelStoreOwner` without saved-state extras throws when the ViewModel takes a
  `SavedStateHandle`.
- A module with `@Inject` but without the plugin, or `@Inject` in Java code, compiles and
  silently leaves the field empty. A class of a module without the plugin is not found.
- Fakes in an app's `androidTest` are not used. `@Inject` there for a type, or a `Lazy` of one,
  that the app itself never requests fails at run time with `NoSuchMethodError`.
- A screen object passed by hand to a ViewModel through a generated function, inside a lambda or a
  data class, is not caught: the ViewModel keeps the screen.
- A library compiled without the plugin loses a qualifier that sits only on a property or field.
- A cycle or a missing implementation that nothing requests gives no error.
- There is no global current activity: a screen's context and activity are given only along a path
  that starts at [that screen](#context-of-a-screen).
- A retained fragment keeps the object of its old activity until the field is read again.
- A ViewModel with a route or a `Navigator` injected in a composable that is not a `@Screen`
  is not checked. Outside its screen it throws when it is created.
- A provider is a top-level function or property. It cannot be in an `object` or a class.
- A `null` from a Java method in a provider is not caught at compile time. A field then says it
  is not initialized, a constructor throws a `NullPointerException`, `Lazy.value` returns `null`.
- A test file with top-level functions or properties must not have the name and package of a main
  file whose provider the test graph uses: both are one class. It is a compile error. An
  incremental build that does not recompile the test file misses it, a clean build reports it.
- There is no `Provider<T>`, no generic types, `object` dependencies, scopes other than
  `@Singleton`, or replacements for a single test class.
- Swift export through `export { swift { } }` of Kotlin 2.5.0 is not supported yet. Use
  `binaries.framework`, or `swiftExport { moduleName }` while Kotlin has it.
- In Kotlin Multiplatform, ViewModel fields work only in Android and JVM code. JS, Wasm and
  other native targets than `iosArm64` and `iosSimulatorArm64` are not supported.
- On iOS the registry relies on `@EagerInitialization`, which Kotlin marks as deprecated and may
  remove. Another eagerly initialized property of yours must not create objects with `@Inject`
  fields: it may run before the graph registers.
- Two modules with a graph in one JVM program give two `com.ioc.generated.Graph` classes. It is
  not reported: the first one on the classpath is used, and a call of a function that only the
  other one has fails with `NoSuchMethodError`.

## More

- [prototype/ARCHITECTURE.md](prototype/ARCHITECTURE.md): how it works.
- [AGENTS.md](AGENTS.md): how to change the plugin.
- [CHANGELOG.md](CHANGELOG.md): what changed in each version.
- [prototype/skills/ioc/SKILL.md](prototype/skills/ioc/SKILL.md): instructions for coding agents that use the library.
