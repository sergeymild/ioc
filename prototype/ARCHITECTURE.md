# Architecture

The user writes `@Inject` on a field or `inject()` in a composable. The compiler plugin turns
it into a call of `com.ioc.generated.Graph`, and generates the body of `Graph` in the
compilation that sees the whole classpath.

## Modules

All five are in [di/](di), an included build. The three runtimes are Multiplatform modules
(`jvm`, `iosArm64`, `iosSimulatorArm64`), the others are JVM modules.

| Module | What it has |
|---|---|
| [di/runtime](di/runtime) | Annotations ([Annotations.kt](di/runtime/src/commonMain/kotlin/com/ioc/Annotations.kt)), `viewModel()` ([ViewModels.kt](di/runtime/src/viewModel/kotlin/com/ioc/ViewModels.kt)), `ViewModelOfView` ([Views.kt](di/runtime/src/jvmMain/kotlin/com/ioc/Views.kt)), `savedStateHandle()` ([SavedState.kt](di/runtime/src/viewModel/kotlin/com/ioc/SavedState.kt)), `ScreenValue` and `screenActivity()` ([Screen.kt](di/runtime/src/jvmMain/kotlin/com/ioc/Screen.kt)) |
| [di/runtime-compose](di/runtime-compose) | `inject()`, `injectGenerated()` and the two composables it is replaced with ([Inject.kt](di/runtime-compose/src/commonMain/kotlin/com/ioc/Inject.kt)). Added only to modules with the Compose compiler plugin |
| [di/runtime-navigation](di/runtime-navigation) | `Route`, `@Screen`, `Navigator`, `AppNavigation()` over Navigation 3. A project adds it itself, nothing else depends on it |
| [di/compiler-plugin](di/compiler-plugin) | Index entries, rewriting of `@Inject` and `inject()`, finding implementations, building and checking of the graph |
| [di/gradle-plugin](di/gradle-plugin) | Attaches the compiler plugin, adds the runtime, finds hidden modules, keeps incremental builds correct, writes the ViewModel functions, prints the result |

`androidx.lifecycle` is `compileOnly` in the runtime. A project that does not use ViewModels
does not get it. In the JVM part of the runtime, `Views.kt` compiles against the Android stubs of
Maven Central and `classes.jar` of `lifecycle-viewmodel-android` and `recyclerview`, all
`compileOnly`, so the build of the plugin needs no Android SDK. Its classes are loaded only when a
view calls them. An app without `recyclerview` is fine: the class is looked up once and
[ioc-runtime.pro](di/runtime/src/jvmMain/resources/META-INF/proguard/ioc-runtime.pro) stops the R8
warning.

## From @Inject to Graph

```mermaid
flowchart TD
    A["Gradle: hash*IocClasses, ABI hash of what the graph can reach (graph only)"] --> B["Gradle: generate*IocGraph writes IocGraph.kt (graph only)"]
    B --> C["kotlinc, FIR: IndexFirGenerator declares ioc.index entries"]
    C --> D["IR: IndexIrExtension fills the entries"]
    D --> E["IR: Injections rewrites @Inject to calls of Graph"]
    E --> F{"graph compilation?"}
    F -- yes --> G["IR: Graph reads all entries, resolves and checks; GraphWriter generates the bodies"]
    G --> H["ReadableGraph writes Graph.kt, index.txt, summary.txt"]
    F -- no --> I["the calls are resolved later, by the module with the graph"]
```

The two tasks are registered for every compilation. They run only for a compilation with a
graph, because only it has `IocGraph.kt` among its sources.

## Who generates what

| Step | Where | Result |
|---|---|---|
| Configuration | `DiGradlePlugin.applyToCompilation` in [DiGradlePlugin.kt](di/gradle-plugin/src/main/kotlin/com/ioc/gradle/DiGradlePlugin.kt) | Runtime dependency, the two tasks, plugin options `test`, `project`, `multiplatform` and `report`. The version of the added artifacts is the one in the manifest of the plugin jar, set in [di/build.gradle.kts](di/build.gradle.kts) |
| Before compilation | `GenerateViewModelFunctions` in [ViewModelFunctions.kt](di/gradle-plugin/src/main/kotlin/com/ioc/gradle/ViewModelFunctions.kt), in modules with Compose | [The ViewModel functions](#viewmodel-functions) as Kotlin sources |
| Before compilation | `HashClasses`, `GenerateGraphAnchor` | `build/ioc-classes/<compilation>.txt`, `build/generated/ioc/<compilation>/IocGraph.kt` with an empty `class Graph`, in Multiplatform modules with `<target>/<compilation>` |
| Frontend (FIR) | `IndexFirGenerator` in [IndexFirGenerator.kt](di/compiler-plugin/src/main/kotlin/com/ioc/compiler/IndexFirGenerator.kt) | For each `@Dependency` function or property, `@Screen` function, class with `@Inject` properties, route and file that calls `inject()` or a ViewModel function: a marker `ioc.index.E_<hash>` (an interface on the JVM, a class on native) and an overload `ioc.index.entry(marker)`. One more marker per compilation, `M_<hash>`, or `T_<hash>` in test code |
| Backend (IR) | `IndexIrExtension` in [IndexIrExtension.kt](di/compiler-plugin/src/main/kotlin/com/ioc/compiler/IndexIrExtension.kt) | `@IndexEntry` (a class) or `@IndexProvider` (a function or property) on each `entry` function, `@TestCode` on the providers and screens of test code |
| IR | `Injections` in [Injections.kt](di/compiler-plugin/src/main/kotlin/com/ioc/compiler/Injections.kt) | An initializer block that sets `@Inject` fields, or getters that fill them on first read; `@StoredQualifiers` on classes and constructor parameters; checks of single declarations, including providers in [Providers.kt](di/compiler-plugin/src/main/kotlin/com/ioc/compiler/Providers.kt) |
| IR | `InjectCalls` in [InjectCalls.kt](di/compiler-plugin/src/main/kotlin/com/ioc/compiler/InjectCalls.kt) | Rewritten `inject()`, `injectGenerated()` and `AppNavigation()` calls, `@IndexCalls` with the requests of each file |
| IR, graph only | `Discovery` in [Discovery.kt](di/compiler-plugin/src/main/kotlin/com/ioc/compiler/Discovery.kt) | The subclasses of a requested type |
| IR, graph only | `Graph` in [Graph.kt](di/compiler-plugin/src/main/kotlin/com/ioc/compiler/Graph.kt) | Resolved graph, errors, report |
| IR, graph only | `ScreenBinding` in [ScreenBinding.kt](di/compiler-plugin/src/main/kotlin/com/ioc/compiler/ScreenBinding.kt) | Which functions need the screen, errors about it |
| IR, graph only | `GraphWriter` in [GraphWriter.kt](di/compiler-plugin/src/main/kotlin/com/ioc/compiler/GraphWriter.kt) | Functions of `com.ioc.generated.Graph` |
| IR, graph only | `ReadableGraph` in [ReadableGraph.kt](di/compiler-plugin/src/main/kotlin/com/ioc/compiler/ReadableGraph.kt) | Text of `Graph.kt` |
| After compilation | `LogGraph` in [LogGraph.kt](di/gradle-plugin/src/main/kotlin/com/ioc/gradle/LogGraph.kt) | The build log line |

The plugin is registered by `DiRegistrar`, its options are read by `DiCommandLineProcessor`.

A module without a graph calls functions of a `Graph` class that exists only as a stub in IR.
The function name is built from the class id and the qualifier by `graphFunction` and
`lazyGraphFunction` in [Index.kt](di/compiler-plugin/src/main/kotlin/com/ioc/compiler/Index.kt),
so both sides get the same name without talking to each other.

## Kotlin Multiplatform

A call of a `Graph` that another module declares works on the JVM, where classes are linked when
they are loaded. A native klib cannot do that: a library would depend back on the module with the
graph, which breaks per-library caches. So one check, `callsGraph` in
[Injections.kt](di/compiler-plugin/src/main/kotlin/com/ioc/compiler/Injections.kt), chooses:

| | JVM, Android | iOS |
|---|---|---|
| A field | `Graph.f()` | `Registry.get(key, type, place) as T` |
| The graph module | functions of `Graph` | the same, and a property that publishes them in [Registry](di/runtime/src/nativeMain/kotlin/com/ioc/Registry.kt) |
| `@Singleton` holder | static field of `Graph` | private top-level property with a `Lazy` |

The key is the name of the `Graph` function. A function of the registry takes the
`ViewModelStoreOwner` of a ViewModel and the values of the screen, `null` where there are none. The screen list is registered
under `navigation-screens`. The properties are marked
`@EagerInitialization`, so they are set before the first call from Swift or `main`, in a
framework, an executable and a test binary. A test graph registers as a test and wins over the
main one, the two are linked into one test binary. For the same reason `Graph` is a private class
on native: two public classes of one name do not link.

Only the first thread of a Kotlin/Native program runs these properties, and the others do not
wait for it (`initRuntime` in the runtime's `Runtime.cpp`). So the registry publishes a whole
immutable map through one volatile reference, and a miss on another thread waits for it, up to
5 seconds. The first thread never waits. A test binary runs all of them before `main`, so a test
cannot see the main graph without the fakes.

Each native graph file has its own name, `IocGraph_<hash>.kt`, of the group, the root project name,
the project, target and compilation. Nothing in it depends on the machine or the folder, as long as
the settings file sets `rootProject.name`.
The Compose plugin puts the screen lambdas into `ComposableSingletons$<file>Kt`, and two classes
of one name in a binary fail at run time with `IrLinkageError`. A test binary always has the
graphs of main and test, and its tests read only the test one, so a test of a program graph has
to link a program.

A native program can hold several graphs, for example when a framework depends on a module with a
framework of its own. The graph of the final module reads the index of all its dependencies, so it
has every key that any of them asks for, and Kotlin/Native initializes the files of a dependency
before the files of the module that uses it. So the final graph publishes last and wins for every
key.

Known limit: a thread that reads while the first one is between two such publications gets the
provider of the graph of a dependency. There is no signal for the end of initialization to wait for.

`expect` declarations are not indexed, the entry is made from the `actual` one.

The Gradle plugin applies the compiler plugin to JVM, Android and native compilations, not to
the metadata ones, which only see common code. `buildsProgram` in `DiGradlePlugin` decides
which of them have a graph (Swift export binaries, which the Kotlin plugin adds to every iOS
target in a build from Xcode, count only in a module that sets `swiftExport.moduleName` or
`flattenPackage`, the only public sign of its own Swift export), `ioc.graph` overrides it
everywhere but in the Android target of a Multiplatform module. A native target without a framework
or executable has none even with `graph.set(true)`. Nothing is decided when a compile task is
configured, a build script may do that before Compose Desktop registers its tasks: the compile task
takes the anchor, the hidden classes and the report directory through providers that are read when
the task graph is built. Task names and `build/` directories have the target in them. A native
compilation has no runtime classpath: the klibs of hidden modules are already on its compile
classpath. It is not incremental, so the ABI hash does not matter there.

Two things differ in the index for klibs, both only outside the JVM: a marker is a class (an
interface breaks `kotlin.incremental.native`), and the file of `entry` has another name than the
file of its marker. The file of a provider from a klib is read from `klibSourceFile`.

## Compose Multiplatform

A shared module without a graph may call `inject()` and `AppNavigation`. If the program has no
graph either, the JVM throws `NoClassDefFoundError` for `com.ioc.generated.Graph`,
`Throwable.explained` of [NoGraph.jvm.kt](di/runtime/src/jvmMain/kotlin/com/ioc/NoGraph.jvm.kt)
turns it into the sentence that `Registry` uses on iOS, for `inject()` and `AppNavigation`. An
`@Inject` field calls `Graph` directly and keeps the raw error.

The two Compose runtimes are built against JetBrains artifacts of old versions (Compose 1.6.11,
lifecycle 2.8.0), which on Android are only redirects to androidx. Constraints on the `jvm`
variant raise androidx to what the library required before (`minCompose`, `minLifecycle`,
`navigation3`, `lifecycle`), so the build of the plugin needs no Android SDK and an Android app
keeps its versions. That `jvm` variant serves both Android and desktop, so
[Platform.jvm.kt](di/runtime-navigation/src/jvmMain/kotlin/com/ioc/Platform.jvm.kt) finds out at
run time whether `android.os` is there.

The functions that the graph calls for a ViewModel (`viewModel`, `savedStateHandle`) are one
source directory, [viewModel](di/runtime/src/viewModel/kotlin/com/ioc), compiled into `runtime`
for the JVM and into `runtime-compose` for native, where only `inject()` creates one.

## Compose

`inject()` is rewritten before the Compose compiler plugin sees the code, so that plugin adds
its parameters to our calls like to any other. Without an order Compose runs first, so the
Gradle plugin passes `-Xcompiler-plugin-order=com.ioc.di>androidx.compose.compiler.plugins.kotlin`.
The rewriting is in [InjectCalls.kt](di/compiler-plugin/src/main/kotlin/com/ioc/compiler/InjectCalls.kt):

| Type | `inject()` becomes |
|---|---|
| ViewModel | `injectedViewModel(place) { Graph.f(it) }` with the owner, its store keeps the object |
| anything else | `injected(place) { Graph.f() }`, which is `remember` |
| anything else on Android | `injectedOnScreen(place, LocalContext) { Graph.screen-f(it) }` |

`injectedOnScreen` asks for the object without a context first. What needs no screen is kept by a
plain `remember`, and `LocalContext` is not read, so a composition without an Android view still
works. The rest answers `null` and is remembered with `LocalContext.current` as the key. The plugin
uses `LocalContext` where it finds it on the compile classpath, on desktop and iOS it does not. A
call of a module without it is marked `withoutScreen` in `@IndexCalls`, and `Graph` rejects the
call if what it asks for needs a screen.

The values of the screen come through [ViewModel functions](#viewmodel-functions). A call of a
function with `@PassedArguments` is a request: `InjectCalls` writes the names of that annotation
into `@IndexCalls`, in the module of the call. The body of the function calls `injectGenerated`,
which is rewritten like `inject()` but records nothing, so a function that nobody calls asks the
graph for nothing. The names are a part of the graph key: `Graph.f--postId-tab(owner, values)` is a
function of its own, whose node resolves only the other parameters. The values are the vararg of
`injectedViewModel`, so they are evaluated by the composition, and read only when the ViewModel is
created. The `key` is not a part of the graph: `injectedViewModel` gives the graph function a
`KeyedOwner` instead of the owner, and `com.ioc.viewModel` unpacks it. The key of the store is the
class name and that key, so two classes with one key do not replace each other. `Graph` rejects a
fake or subclass that does not have parameters of the same names and types. `inject()` itself has a
`vararg positional: PassKeyByName`, so `inject("a")` is a type error of Kotlin and not a key.

A call is not a declaration, so FIR predicates do not see it, and an index entry has to be
declared before bodies are resolved. So there is one entry per source file that imports
`com.ioc.inject`, `com.ioc.*` or a name like `inject...`, or calls such a name, with `@IndexCalls`
listing the calls of the file. A call of `inject()` in a file without the import is a compile error.
Its marker is a hash of the path of the Gradle
project in the build tree (option `project`), the module name, the package, the file name and
the number of the file among those where all of these are equal. Paths of the file system are
not in it, so the build cache stays relocatable. The project path tells apart two modules that
have the same module name, such as `:login:ui` and `:profile:ui`.

An incremental build deletes all generated outputs and only compiles changed files again. The
generator records each of these files with `recordDirtyDeclaration`, the same way Kotlin does
for files that a predicate matched, so they are compiled every time and no call is lost.
Without it a change in an unrelated file would drop their requests from the graph, the price
for 50 such files is roughly 1.1-2.2 s instead of 0.2-0.4 s.

## ViewModel functions

`inject(vararg)` could not give the call real types, names and defaults, so the build writes a
composable for every ViewModel that takes data.

It is a source file and not a FIR declaration of the compiler plugin, because IDEs do not show
declarations of third-party compiler plugins by default.

1. Every module with the plugin publishes its Kotlin sources as a variant `iocSources` of its API
   (`publishSources` in [DiGradlePlugin.kt](di/gradle-plugin/src/main/kotlin/com/ioc/gradle/DiGradlePlugin.kt),
   [VariantSources.kt](di/gradle-plugin/src/main/kotlin/com/ioc/gradle/VariantSources.kt) for Android).
   Sources under `build/` are left out.
2. `select*IocSources` and `generate*IocViewModels` are registered per source set on the JVM and in
   Multiplatform, per variant and test component on Android. The first reads the module's sources
   and those of the project dependencies on its compile classpath as text
   ([SourceSelection.kt](di/gradle-plugin/src/main/kotlin/com/ioc/gradle/SourceSelection.kt)) and
   copies the few files that can change a function: the ViewModels of the module that may take data,
   the declarations they mention, the files with `@Dependency` that mention such a class, those with
   the word `Qualifier` and those that declare a function named like `inject*` or `empty*`. It takes
   more than needed when in doubt. Without such a ViewModel it copies nothing and the parser does not
   start. A body change in any other file leaves the copies, and so the second task, as they were.
3. [ModuleSources.kt](di/gradle-plugin/src/parser/kotlin/com/ioc/gradle/ModuleSources.kt) runs in a
   worker with `kotlin-compiler-embeddable` on its own class loader. It only parses: names are looked
   up through imports, packages and the declarations in those sources. It decides which classes are
   ViewModels and which parameters are data.
4. The written function carries `@PassedArguments(names)` and calls `injectGenerated`, which needs
   the opt-in `GeneratedInjectApi`.

The parser cannot see into libraries. When `Graph` finds an enum, data or value class that it cannot
build in a ViewModel that was requested through a function, it says so: the class is not in the
sources the parser read. `Graph` also checks what the parser could not: a passed parameter has no
qualifier, and no `@Dependency` returns its type.

## Navigation

A screen needs no code in its module: `@Screen` functions are indexed like providers, with
`@IndexProvider`. Route classes are indexed as `@IndexEntry`, FIR takes every `@Serializable`
class when `com.ioc.Route` is on the classpath and `IndexIrExtension` keeps only the routes.

`Graph` gets `navigation-screens()`, written by `GraphWriter`: one `AppScreen` per route with its
class, its serializer and a composable lambda that calls the screen function, the route as its
only argument. The other parameters take their defaults, which were rewritten in the module of
the screen. The lambda is made in IR with `@Composable` on the function and its type, the Compose
compiler plugin runs later and treats it as written by hand, so it must run after our plugin.
`InjectCalls` replaces `AppNavigation(start)` with `screenNavigation(start) { navigation-screens() }`
and `inject()` of a `Navigator` with `injectedNavigator(place)`. `AppNavigation` in a module
without a graph is a compile error, except in test code and in a Multiplatform module (option
`multiplatform`): the Android target of a shared module never has a graph.

[AppNavigation.kt](di/runtime-navigation/src/commonMain/kotlin/com/ioc/AppNavigation.kt) is plain
library code:

- the back stack lives in a ViewModel of the nearest `ViewModelStoreOwner`, an activity or a
  fragment, saved in its `SavedStateHandle` with a polymorphic serializer built from the list of
  screens. It is the `Navigator`, so a ViewModel of a screen holds an object that lives as long
  as itself, not an activity;
- the key of that ViewModel is a random id kept with `rememberSaveable`, so every call of
  `AppNavigation()` has its own stack. Keys in the saved state are not class names, R8 renames
  those per build. A call that leaves the composition may come back (a saveable holder, a
  fragment on the back stack), so its stack is not cleared before its owner;
- a new stack replaces a saved one that cannot be read. Any `RuntimeException` is caught there,
  a serializer of the user may throw its own;
- each entry has a random id as its `contentKey`, so equal routes do not share state. Its
  `Navigator` carries the id: `back()` and `replace()` work only while the entry is on top;
- `Navigator` checks that it is on the main thread, so no other thread sees a half-changed stack;
- the owner of an entry is wrapped to put the route and the `Navigator` into its
  `CreationExtras`. A `Graph` function of a ViewModel reads them with `screenRoute` and
  `screenNavigator`, like it reads a `SavedStateHandle`;
- the list of screens is passed as a function and built once, when the stack is created.

Which route a request has to match is written into `@IndexCalls`: for a call inside a `@Screen`
function, the class of its route.

## Index entries and hidden modules

IR can find functions by a known name but cannot list a package. So a module writes
overloads of one function, `ioc.index.entry`, and each overload has its own marker type.
`Graph` asks for all of them. `@IndexEntry` is written for a class with `@Inject` fields and for
a route, it holds the class id and the injected fields with their types, qualifiers and `Lazy`
marks. Constructors are not in the index: `Graph` reads them from the classes.

For a provider `@IndexProvider` holds only its package and name. `Graph` takes every top-level
`@Dependency` function and property with that name from the classpath, so overloads need
nothing more. The hash of its marker includes the project, the module and the file name,
because two modules may declare the same name. A provider is matched by its return type and
qualifier only, not by supertypes. When discovery finds one class for a key and the class has a
provider, `Graph` resolves the key as a request for the class (`onlyClass`), so both keys share the
node. A test class with a provider is a candidate even when the graph cannot construct it, so it
is never dropped in favour of a main class. A constructor and a provider are both a `Source` with an
`IrFunction`, so the rest of resolution does not tell them apart. In a test graph a provider
declared in the compilation itself is a fake, and so is one of another test code module, such as
`testFixtures`: a test code compilation adds `@TestCode` to its `@Dependency` declarations and
`@Screen` functions.

A module that another module uses with `implementation` is not on the compile classpath of
`:app`. `hiddenClasspath` in `DiGradlePlugin` takes the runtime classpath, removes the
components of the compile classpath and adds the rest to the `libraries` of the compile task.
Project modules and external libraries are treated the same. The compile and runtime
classpaths are resolved consistently, so the graph is built from the library version that runs.
The code of the app module can see these classes too.

A qualifier of a class or a constructor parameter cannot always be read from another module: it
can sit on a property or field, and type arguments of an annotation are lost. `Injections` copies
it to `@StoredQualifiers` on the class or the parameter.

## Finding implementations

Implementations are not indexed. For each requested type `Graph` asks
[Discovery](di/compiler-plugin/src/main/kotlin/com/ioc/compiler/Discovery.kt) for its
subclasses, direct or not. They come from three places:

- the classes of the compilation itself, from IR;
- on the JVM and Android, the class headers of the marked classpath entries and of the own output
  directory, where an incremental build keeps the files that it did not compile
  ([JvmDiscovery.kt](di/compiler-plugin/src/main/kotlin/com/ioc/compiler/JvmDiscovery.kt));
- on native, the metadata of the marked klibs
  ([KlibDiscovery.kt](di/compiler-plugin/src/main/kotlin/com/ioc/compiler/KlibDiscovery.kt)).

Every compilation with the plugin writes a marker, a class in `ioc.index`: `M_<hash>`, or
`T_<hash>` in test code, which `testFixtures` count as. The hash is of the group, the root project,
the project path and the module name, so that a published module does not collide with one of the
app. Being a class, the marker is part of the ABI hash. Other libraries are not searched.

A class can reach the requested type through a type that no marked entry has: the JDK, a library
without the plugin, a Java class. `Discovery` loads those with the compiler's finder and follows
their supertypes. They are only links. On the JVM a header is a candidate if its
`@kotlin.Metadata` says it is a class, so Java classes are never implementations, in any module.
The names of nested classes come from `InnerClasses`, a `$` can be a part of a name.

`KlibDiscovery` reads klibs with internal compiler API (`KlibLoader`, the metadata protobuf,
`konanLibraries`). Check it on every Kotlin upgrade.

`Graph` takes the candidates that are not abstract or annotation classes. Those it cannot call,
and the classes that Android creates, are kept with the reason for the error text. A public or
internal `object` or unbuildable class in test sources is an error itself unless a provider of the
test decides that key. A found class is added to a key that has no provider; a class from test
sources also beside a provider from main code, and a main class beside a fake provider, for the
report. Then the fakes win. For a type that is not abstract only subclasses from test sources or
with a qualifier are taken, and the type itself. A class of a platform type that is not abstract is
not searched.

A requested class that is built by its own type only has to be not private itself, but on native it
and its outer classes have to be public or internal: the graph is another file, and a use of a
file-private class there links to an `IrLinkageError`.

## Incremental rebuilds and the ABI hash

The graph depends on classes that no source file of the app module mentions. Kotlin
incremental compilation would not rebuild it. So `IocGraph.kt` holds a constant with a hash of:

- the source files of the compilation and of its associated compilations, with the Java and
  generated sources of Android variants ([VariantSources.kt](di/gradle-plugin/src/main/kotlin/com/ioc/gradle/VariantSources.kt));
- the hash of the classes of the classpath, including hidden modules, that the graph can reach.

The classpath hash is an ABI hash, `abi` in
[Abi.kt](di/gradle-plugin/src/main/kotlin/com/ioc/gradle/Abi.kt). It drops method bodies,
debug data, private and synthetic members, local classes and synthetic classes, except the file
classes with declarations: a part of a `@JvmMultifileClass` file and a `@file:JvmSynthetic` file.
A changed method body in a library does not recompile the app. A changed constructor or annotation
does.

`abi` runs in `HashAbi`, a cacheable artifact transform: one jar or class directory in, a record of
each class out ([Reach.kt](di/gradle-plugin/src/main/kotlin/com/ioc/gradle/Reach.kt)): name, ABI hash,
supertypes, the class names it mentions and whether it is a root. The `hash...IocClasses` task finds
the records that the graph can reach and hashes their sorted names and hashes. So only an artifact
whose compile classpath snapshot changed is parsed again, and libraries are parsed once. An Android
compilation takes `android-classes-jar` as the input. A native
compilation has no class files and hashes an empty list.

Gradle leaves an artifact that no transform takes out of the view without an error. So in a JVM
compilation the artifacts of other types (`zip`, `test-jar`, a custom `type`) are hashed by the
task itself, on every run.

Reached are:

- the roots: classes that mention anything of `com.ioc`, so annotated classes and all index
  entries, and every Kotlin file class, with the facade and the parts of a multifile class
  (top-level functions, properties and typealiases);
- every class whose simple name is a word of the sources of the compilation, and every class
  without a package, with their subclasses;
- every class that a reached class mentions in its signatures, annotations or metadata, and its
  subclasses, because implementations are found without annotations. `java.lang.Object` and
  `java.lang.Enum` are left out, an enum is reached through its interfaces;
- the supertypes and outer classes of a reached class, without their other subclasses;
- every subclass of a supertype that is not on the classpath, such as a class of the JDK or of
  `android.jar`, because it may hide any interface.

It is more than the graph reads, on purpose: a stale graph is worse than an extra rebuild. So a
new exception, `Parcelable`, subclass of a class of the JDK or Android, or file with top-level
declarations changes the hash, even if nothing uses it. The task reads only its inputs and never
the result of the last graph, so it works with the build cache. It reads the sources, so it runs
after a source change too.

A known limit: an enum is not reached through the interfaces of `java.lang.Enum`. Where a graph
asks for `java.io.Serializable` or `java.lang.constant.Constable` itself, a new enum does not
rebuild the graph, so its error, or its name in the message of a test graph, appears only when
something else rebuilds it. What the graph creates is never affected.

A new class that nothing reaches leaves `IocGraph.kt` as it was. The compile task of the app
still runs when its classpath changes, as without the plugin, but it compiles nothing.

## Test graphs

A compilation whose name ends with `test` gets the option `test=true` and its own graph,
whatever `ioc.graph` says. A `testFixtures` compilation gets `test=true` and no graph. An app's
`androidTest` is the exception: it has no graph and uses the app's one, so only types that the app
requests exist there.

In a test graph:

- a provider or a class of the test compilation is a fake, and fakes win over main
  implementations with the same key;
- a missing implementation, a cycle or two main implementations do not fail the compilation,
  the function of that key throws `IllegalStateException` when called. A qualified `Lazy`
  without a provider is such a missing implementation. Two fakes, an unsupported `Lazy` or a
  wrong ViewModel still fail it;
- a test file that has the facade class name of a main file with a used provider fails it,
  because the test classpath would run the test one;
- a ViewModel field may be in a class that is not a `ViewModelStoreOwner`.

The anchor file of a test compilation exists only when it has test sources.
The check for hidden file classes is made only on the JVM.

## Generated code

**Ordinary request.** A function of `Graph` that calls the constructor, the provider function or
the property getter with the results of other functions. Fields of built objects are filled by their own initializer block.

**Default values.** A ViewModel parameter of an enum, data or value class with a default, without a
qualifier and a provider, always keeps the default. A parameter with a default for which `Graph` has
nothing (`isMissing`) is
marked in the `Request`: the generated call leaves its argument out, so the compiler fills it, on
the JVM, Android and native alike. It is a property of the node, not of the request that led to
it. The default is read from the IR of the declaring class, also of a library, and the metadata
bit that says there is one is part of the ABI hash, so adding or removing a default rebuilds the
graph.

**Context and Application.** When `android.content.Context` is on the classpath of the graph
compilation, `Graph` adds `androidContext()` and `androidApplication()` of
[AndroidApplication.kt](di/runtime/src/jvmMain/kotlin/com/ioc/AndroidApplication.kt) as providers
of these keys, unless a provider of the project has the key. Everything else is the ordinary
path, so they show in the report and `Graph.kt`. They read
`ActivityThread.currentApplication()` on every call. The other ways do not cover a second process
of an app without its own `Application`: a `ContentProvider` (and so `androidx.startup`) is only
installed in its process, generated code needs a class to live in.

The generated code of an `Application` subclass does not remember it for these functions. It could
only do so at `onCreate`, and by then `currentApplication()` already returns it: the framework sets
it right after `attachBaseContext`. A remembered one would have to be checked against
`currentApplication()` anyway, or it stays when a test creates the next application without such
code (`@Config(application = ...)`) or an instance that Android never attached.

An `Application` subclass is constructed before there is a context, so `Injections` does not fill
its fields in an initializer. Their getters fill them on the first read, like ViewModel fields,
and calls of the getters are put at the start of `onCreate`, which is declared if the class only
inherits it. Every field has a `ReentrantLock` of its own beside it: the getter checks the field,
takes the lock and checks again, so threads that read it at once get one object, and one field does
not block another. The getter creates the lock too when a base class constructor reads the field
before the initializer has run. The field is `@Volatile`.

**The context of a screen.** `@ScreenContext` is a qualifier of the runtime, and a request for
`android.content.Context` with it, without a provider in the project, is answered by the place
that the path starts at. There is no holder of a current activity: the context travels as an
argument.

- A request for `android.app.Activity` or a subclass of it from `android` or `androidx`, without a
  qualifier and a provider, is the same, `screenActivity` unwraps the context. `ScreenBinding`
  knows which types each node needs: what the class of the place can never give is a compile error,
  the rest is checked at run time.
- `Graph` resolves such a request to a node that returns its argument. `ScreenBinding` in
  [ScreenBinding.kt](di/compiler-plugin/src/main/kotlin/com/ioc/compiler/ScreenBinding.kt) then
  marks every node that reaches it, through `Lazy` too, rejects the paths that would keep the
  object (`@Singleton`, a ViewModel) and the places without a screen. The function of a marked
  node takes `screen`.
- A module without a graph cannot know whether a request needs a screen: the implementations may
  be elsewhere. So every `@Inject` field of a screen class calls `screen-<key>(screen)`, which
  returns `null` only when it needs a screen and gets none. The graph writes it for every key that
  is not a ViewModel, so that code that the graph never saw, such as `androidTest`, can call it,
  and `screen-lazy-<key>` for every key that is requested with `Lazy`. The initializer calls it with `null`:
  a field that needs no screen is filled by the constructor as before.
- For the others the getter reads a `ScreenValue` of
  [Screen.kt](di/runtime/src/jvmMain/kotlin/com/ioc/Screen.kt), kept beside the field. It asks the
  object for its context on every read: an activity is its own, a fragment and a View have
  `getContext()`.
  Without one, or in an activity that is not attached yet, it throws. It keeps one value per
  context and activity found in it, and creates another when either changes: a fragment attached
  again, a `MutableContextWrapper` with a new base. A `Lazy` field is the `ScreenValue` itself, so
  the context is taken at `value`. A value set by hand wins over both.

**@Singleton.** On a class or a provider function. One instance per process, created on first use.
On the JVM it is a private static `@Volatile` field of `Graph`: the function returns it when it is
set, else takes the lock of this singleton, checks the field again and creates the object. No class
or lambda is added per singleton.
[SingletonLocks](di/runtime/src/jvmMain/kotlin/com/ioc/SingletonLocks.kt) creates a lock at the
first creation, so a slow singleton does not block another one. On native it is a property with
`singleton()` ([Singletons.kt](di/runtime/src/commonMain/kotlin/com/ioc/Singletons.kt)), a small
wrapper over `kotlin.lazy` (see the table above). Both detect that an object is requested while it
is being created and throw `IllegalStateException`. After an exception the next access tries again.

**Lazy.** A second function per key returns `lazy { <the ordinary function> }`. `Graph`
resolves what is behind a `Lazy` after the rest, so it does not count as a cycle.

**ViewModel.** The field becomes nullable and its getter fills it on first access, because a
screen's `ViewModelStore` is not ready while an activity or a fragment is constructed. `isInitialized` is
rewritten to a null check. The graph function takes the owner and calls `com.ioc.viewModel`,
which goes through `ViewModelProvider` with a generated initializer. A `SavedStateHandle`
parameter is built from the `CreationExtras` of the owner. An owner that is not a
`ViewModelStoreOwner` (a test class) gets a new ViewModel with an empty handle.

**ViewModel of a View.** A class that is a `View` and not a `ViewModelStoreOwner` gets a private
field `<name>$ioc` beside each ViewModel field. An initializer block puts a `ViewModelOfView`
there when the view is constructed (the getter does it if a base constructor reads earlier), and
the getter returns `get(<the field>)`: a value assigned by hand, else the live instance. After the
first read it does no lookup and allocates nothing. The graph function is the same as for a screen,
it gets the `ViewModelStoreOwner` of the view. `isInitialized` becomes `isViewModelSet`.

- A holder ViewModel in the store of the screen knows the owners of its views, one per view, and
  clears them with the screen. The only global state is the map of instances kept for rotation.
- `ViewModelOfView` listens to the attach state of its view from the start. On detach
  `isChangingConfigurations` of the activity tells rotation apart. Otherwise it posts a message and
  clears if the view is still detached, so a move keeps the ViewModel. On attach, or a read right
  after it, a changed `ViewModelStoreOwner` clears it. `onDetachedFromWindow` of the view runs
  before the listeners, and reads during the detach see the same instance.
- At detach for rotation the tree decides whether the view can be found again (rule in the README).
  The instance is then kept in a map by `ViewModelStore` and path, and the recreated view takes it
  when it is attached, so no holder ViewModel is put into a screen whose views never read. An
  instance that nothing takes is cleared by a message posted from a message: the first runs before
  the first layout of the recreated screen, the second after it.
- There are no saved state extras, so `Graph` rejects a `SavedStateHandle` in such a ViewModel.

## What it costs

The aim is an app that starts and builds like one wired by hand. What the code does for it:

| Cost | How it is kept low |
|---|---|
| Classes in the APK | a singleton is a static field of `Graph`, no class of its own. `lazy { }` is generated only for keys that are requested with `Lazy` |
| Start-up | the graph creates nothing before a request. A singleton that exists is one read of a volatile field, its lock is made at the first creation |
| Build after a change that the graph cannot reach | `reachable` leaves the class out of the hash, so `IocGraph.kt` stays the same and the graph is not compiled again |
| Build after any other change | `HashAbi` parses only the changed artifact, the task hashes its records |

A ViewModel still has one lambda, the initializer of its factory. On iOS a singleton still has a
`Lazy`, see [Generated code](#generated-code).

[benchmarks/](../benchmarks) measures it against the same app without DI and against other
frameworks, the numbers are in [RESULTS.md](../benchmarks/RESULTS.md).
