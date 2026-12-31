# DI framework comparison

A generated Android multi-module app, written once per DI variant, and the scripts that measure
it. Only DI declarations differ between the variants: classes, modules, module dependencies,
screens and tests are the same.

One rule holds for all of them: every variant is written the way its own docs recommend.

The measured tables are in [RESULTS.md](RESULTS.md), the raw data in [results/](results). Do not mix
`results/measurements.jsonl` with your own measurements: the medians would blend two machines.

## Variants

| Variant | Version | How it is set up | Docs |
|---|---|---|---|
| `none` | - | one hand-written `AppGraph` class in `:app`, lazy singletons and factory functions | - |
| `ioc` | this repository, `prototype/di` as an included build | plugin on every module with classes | [README](../README.md) |
| `dagger` | Dagger 2.61, KSP 2.3.16 | `@Inject` constructors, a `@Binds` and a `@Provides` module per Gradle module, one component in `:app`, `@AssistedInject` ViewModel factories, `dagger.fastInit` in `:app` ([compiler options](https://dagger.dev/dev-guide/compiler-options)) | [dev guide](https://dagger.dev/dev-guide/), [KSP](https://dagger.dev/dev-guide/ksp) |
| `hilt` | Hilt 2.61, androidx.hilt 1.4.0 | `@InstallIn(SingletonComponent::class)` modules, `@HiltViewModel`, `hiltViewModel()` | [Android](https://developer.android.com/training/dependency-injection/hilt-android), [multi-module](https://developer.android.com/training/dependency-injection/hilt-multi-module) |
| `koin` | Koin 4.2.2 | a `module { }` per Gradle module with `singleOf`/`factoryOf`, a lambda where a dependency has a qualifier, `koinViewModel()` | [insert-koin.io](https://insert-koin.io/docs/reference/koin-core/dsl) |
| `koin-annotations` | Koin 4.2.2, compiler plugin **1.3.0-Beta1** | `@Module @ComponentScan` per Gradle module, `@KoinApplication`, compile safety on | [compiler plugin](https://insert-koin.io/docs/setup/compiler-plugin) |
| `metro` | Metro 1.6.1, metrox-viewmodel-compose | `@ContributesBinding`, `@ContributesTo`, one `@DependencyGraph`, `ViewModelGraph` | [metro](https://zacsweers.github.io/metro/latest/), [ViewModel](https://zacsweers.github.io/metro/latest/metrox-viewmodel/) |
| `kotlin-inject` | kotlin-inject 0.9.0, kotlin-inject-anvil 0.1.7, KSP 2.3.16 | `@ContributesBinding`, `@ContributesTo`, one `@MergeComponent`, `@Assisted` factory functions | [kotlin-inject](https://github.com/evant/kotlin-inject), [anvil](https://github.com/amzn/kotlin-inject-anvil) |

All with Kotlin 2.5.0, Gradle 9.9.4, AGP 9.5.3, Compose BOM 2026.12.00, JDK 21.

What did not work as published:

- Hilt 2.61 on Kotlin 2.5.0 fails with `Provided Metadata instance has version 2.5.0, while maximum
  supported version is 2.4.0`. The `hilt` variant forces `kotlin-metadata-jvm` 2.5.0, the
  workaround of [google/dagger#5415](https://github.com/google/dagger/issues/5415).
- Koin compiler plugin 1.2.4, the last stable one, fails on Kotlin 2.5.0 with
  `NoSuchMethodError: ... IrUtilsKt.hasDefaultValue`. The variant uses 1.3.0-Beta1, which works.
- Dagger 2.61 with KSP can deadlock when several KSP tasks run at once in a fresh daemon: the
  workers wait for each other in the class initialization of `XTypeName` and `XClassName` (shaded
  XProcessing). It happened in `hilt` builds. Before the turn of a variant `build.py` builds it from
  `clean` with one worker, so the processors run one at a time and the classes are initialized before
  a build with several workers. A build that still hangs is stopped after `--limit` seconds and not
  counted. The other scripts stop after a while, run them again then, or use `check.py --workers 1`.
- kotlin-inject 0.9.0 did not finish on an earlier `large` project whose longest chain was about a
  hundred classes: after 13 minutes its processor was still in `TypeResultResolver.isCacheable`, a
  recursion over the graph. With depth 15 it builds.
- kotlin-inject-anvil is in maintenance mode, as its README says.
- The Koin compiler plugin makes `:app:compileDebugKotlin` run in every build. That is its
  [`strictSafety`](https://insert-koin.io/docs/reference/koin-annotations/options) option, which it
  turns on for the module that starts Koin. The variant keeps the default.

## The project

| Size | Gradle modules | Injectable classes | Screens |
|---|---|---|---|
| small | 11 | 100 | 4 |
| medium | 30 | 600 | 10 |
| large | 100 | 3000 | 39 |

`:app`, `:base` (a `Node` interface), `:ui`, `:thirdparty` (classes without annotations, given
through providers), `:core:aN:api` (interfaces), `:core:aN:impl` (JVM modules), `:feature:fN`
(Android libraries with a Compose screen, a ViewModel with `SavedStateHandle` and use cases; every
fifth feature also a ViewModel with a run-time value). Each core area has two implementations of
one interface behind qualifiers. The generator is deterministic, the seed is in
[bench/model.py](bench/model.py).

A unit test opens every screen and compares the object graph of the ViewModels with the one the
generator expects: the same classes, and the same instance wherever a singleton is shared.

### Depth

Depth is the number of classes on the longest chain from a ViewModel, the ViewModel included. It is
exactly 15 in all three sizes, so size is not mixed with depth. Size is still not the only
difference: a screen of a larger project also reaches more classes (76, 202 and 465 in the median).
A second series has the `medium` project with depth 5, 15 and 30: the same classes, modules,
screens and singletons and nearly the same number of dependencies. `--depth` picks it, `check.py`
and `build.py` fail if the longest chain differs.

| project | injectable classes | edges | module dependencies | singletons | depth, max | depth, median screen | classes reachable, median screen (max) | non-singletons created, median screen (max) | first screen: depth / reachable / created |
|---|---|---|---|---|---|---|---|---|---|
| small | 100 | 204 | 33 | 43 | 15 | 14.5 | 76 (82) | 65 (72) | 15 / 79 / 66 |
| medium, depth 5 | 600 | 1368 | 142 | 235 | 5 | 5.0 | 116.5 (128) | 96 (138) | 5 / 97 / 86 |
| medium | 600 | 1297 | 133 | 235 | 15 | 14.0 | 202.5 (251) | 205.5 (275) | 15 / 197 / 202 |
| medium, depth 30 | 600 | 1283 | 134 | 235 | 30 | 23.5 | 239 (347) | 265 (458) | 30 / 223 / 261 |
| large | 3000 | 6569 | 505 | 1108 | 15 | 13 | 465 (608) | 434 (666) | 15 / 401 / 456 |

"Reachable" are the distinct classes under the ViewModel of a screen. "Non-singletons created" are
the objects without `@Singleton` that building this ViewModel creates, itself included. A class
takes at most one unscoped dependency where the generator can choose, so the number grows with the
depth and does not multiply.

Depth 15 and 30 are close in both numbers. Depth 5 is not: a screen reaches about half as many
classes and creates less than half as many objects, a chain of five ends before an area of the
graph is used up. At depth 5 a shorter start-up can come from fewer objects, not only from the
shorter chains. Build times between depths compare nearly the same wiring, not exactly the same:
1368, 1297 and 1283 dependencies between classes and 142, 133 and 134 between Gradle modules.

## Run it

Needs Python 3.9, JDK 21 in `JAVA_HOME`, an Android SDK in `ANDROID_HOME`, macOS or Linux. All
builds go to `build/`, with an own Gradle user home `build/gradle-home`, `--max-workers=4`, 3 GB
for the Gradle daemon and 3 GB for the Kotlin daemon. `BENCH_WORKERS=2` lowers the workers of every
script on a shared machine; do not set it for timed runs.

If Maven Central answers `429 Too Many Requests`, set
`BENCH_MAVEN_MIRROR=https://maven-central.storage-download.googleapis.com/maven2/`.

```bash
python3 generate.py --size large                 # only write the projects to build/projects
python3 check.py --size small --changes          # build and test every variant and every change
python3 check.py --size medium --depth 30        # the same for another depth
python3 -m unittest discover -s tests -t .       # parsing of the start-up output
python3 complexity.py                            # results/complexity.jsonl and patches/
python3 mistakes.py                              # results/mistakes.jsonl
python3 build.py --size medium --rounds 10       # build times
python3 size.py --size medium                    # release APK with R8
python3 startup.py --serial <serial> --size medium --runs 30
python3 night.py                                 # every timed build and size, unattended
python3 tables.py results/*.jsonl                # the published tables, see "One night" for your own
```

Rough times on an 18-core Apple Silicon Mac after the first run has downloaded everything:

| Run | Time |
|---|---|
| `check.py --changes` (small) | 10 min |
| `mistakes.py` | 20 min |
| `complexity.py` | 1 min |
| `night.py`, everything below | 6 hours |
| - `medium`, 10 rounds | 1.5 hours |
| - `large`, 5 rounds | 1.7 hours |
| - depth 5 and 30, 10 rounds | 1.7 hours together |
| - APK size of the three sizes | 1 hour |
| `startup.py --runs 30`, one project | 20 min |

### One night

`night.py` runs, in this order: `medium` for 10 rounds and its APK size, `large` for 5 rounds, depth
5 and 30 on `medium` (`clean` and `constructor-parameter`, 10 rounds), and the APK size of `small` and
`large`. The release builds of `size.py` use one worker.

```bash
python3 night.py > build/night.log 2>&1
python3 tables.py build/results/night.jsonl results/complexity.jsonl results/mistakes.jsonl
```

It writes `build/results/night.jsonl` after every build. Run the same command again after an
interruption or to fill gaps: valid runs that are already there are skipped, the rest is done. Before
each timed run it waits up to 5 minutes (`--settle`) for a quiet machine. A failed step does not stop
the next one, and the last line names the steps that failed or left gaps. It keeps a Mac awake with
`caffeinate` and stops only the Gradle daemons of `build/gradle-home`. Delete the file to start over.

Start-up needs a phone and is a separate command for each project:

```bash
python3 startup.py --serial <serial> --size medium --runs 30
python3 startup.py --serial <serial> --size medium --depth 5 --runs 30
python3 startup.py --serial <serial> --size medium --depth 30 --runs 30
```

These runs go to `build/results/measurements.jsonl`, add that file to the `tables.py` command.

`--variant <name>` limits any script to some variants. Measurements are appended to
`build/results/measurements.jsonl`, `--output` changes the file.

### build.py

Scenarios of `:app:assembleDebug`, with configuration cache and incremental compilation on and
the build cache off:

| Scenario | What changes |
|---|---|
| `clean` | `clean` first, not timed |
| `no-change` | nothing |
| `private-body` | the body of a private function in `:core:a0:impl` |
| `new-public-class` | a new public class in `:core:a0:impl`, without DI |
| `constructor-parameter` | one more constructor parameter of a class deep in the graph, with what the variant has to declare |
| `new-dependency` | a new class with its declaration, injected into a feature |

The variants take turns, in an order shuffled for every round with a fixed seed. Before its turn a
variant is built from `clean` with one worker, not timed, and after each change it is built back
untimed. If an untimed build fails,
the variant is skipped in that round.

The Gradle daemon has 3 GB of heap and 4 GB of metaspace. After a build in which the daemon started
or ran out of memory, timed or not, and after a timeout, the variant is built from `clean` with one
worker before the next timed run. This also keeps the KSP deadlock away.

A run is not counted if the build fails, if the daemon started or ran out of memory in it, if an
expected compile task did not execute or if `clean` took something from the build cache. Before each
timed run the script waits until the CPU is less than 15% busy (`--max-busy`), else the run is
marked `loaded` and left out too. A run that is not counted is repeated, at most `--retries` times
(3). The load right after a build is recorded as `busy_after`; it includes what is left of the build
itself, so it does not mark a run. The tables show how many runs count. The script ends with a list
of the runs that have no valid result and exit code 1.

What compiled in `no-change` is recorded and listed under the table. The script refuses to start on
a busy machine without `--allow-loaded` or `--resume`, and results with `--allow-loaded` or with
less than 5 rounds are marked smoke. Task times come from a build service added with an init script.
The work of a compiler plugin (`ioc`, `metro`, `koin-annotations`) is inside the Kotlin compile
tasks and shows only as the difference to `none`.

### startup.py

Release builds with R8, installed side by side as `bench.<variant>`, compiled with
`cmd package compile -m speed` (`--compile` to change; `--compile install` leaves the apps as the
system installed them, for phones whose firmware refuses the command), then cold starts with
`am start -W`, the variants taking turns in a shuffled order. The first round is dropped. A start
that is not `COLD` or lacks a mark is recorded as invalid and repeated, at most `--retries` times.
The device serial is not written to the results. The apps are uninstalled at the end.

The marks in logcat (`DiBench`):

- `graph`: the whole `Application.onCreate`, with the creation of the container.
- `activity`: `super.onCreate` of `MainActivity`, where Hilt injects the activity.
- `factory`: reading the activity's default ViewModel factory, which Hilt builds from its graph, and
  in `metro` the factory of the graph.
- `viewModel`: getting the first ViewModel in the composable, also a section in the trace.
- `screen`: from the first line of `MainActivity.onCreate` to the first ViewModel.

The first four are container work without Compose, the table adds them up. `screen` also holds the
first composition, which is many times longer than the DI in it, so `graph` + `screen` is shown only
as the difference to `none` in the same round, with its spread. A spread that crosses zero says that
the run cannot tell them apart. `dagger`, `kotlin-inject` and `none` take the factory of one
ViewModel from the graph while composing, which is in `screen` and in none of the four.

`--resume` keeps the valid runs of `--output` and does the rest. A failed `adb` call makes one run
invalid. The script ends with a list of the runs without a result and exit code 1.

## How complexity is counted

`complexity.py` renders each variant and the same project without any DI, both without a column
limit: a call or a declaration is one line, however long, and annotations keep their own line. The
generated projects that are built wrap at 120 columns. Without this, a class line that gains
`@Inject constructor` is split and every parameter counts as changed. Imports and Gradle lines are
counted apart, tests are not counted. The table leads with the first two of three measures, per class:

- "Added or changed lines": the lines of a variant that are not in the DI-free sources, so a class
  line that only gains `@Inject constructor` counts.
- "Words added": identifiers, keywords and the words inside strings that a file has more of than
  without DI. It does not depend on the layout. Strings count because Koin names qualifiers with
  them.
- "Net lines", last in the table: the lines of the variant minus the lines without DI. They depend
  on the layout that the generator writes.

The counts do not show the price of `ioc`'s way: the wiring is not visible in the class. A class
without an annotation does not say that the graph builds it, or which implementation a request gets.
`build/ioc/<compilation>/index.txt` and `Graph.kt` show that, and are not part of the sources.

The typical changes are applied to the model, and the patch of each variant is the difference of its
sources before and after, without a column limit, in [patches/](patches). `bare` is the same change
without DI. A fake in a test follows the docs:

| Variant | How the fake replaces the real class | Where |
|---|---|---|
| `dagger` | the faked binding moves to its own module, a test component takes a fake module instead ([testing](https://dagger.dev/dev-guide/testing)) | the tests that build that component |
| `hilt` | the same own module, replaced with `@TestInstallIn` ([testing](https://dagger.dev/hilt/testing.html)) | every Hilt test of the source set |
| `ioc` | a class in the test sources | the whole test source set |
| `koin`, `koin-annotations` | `loadKoinModules` | from that call until Koin is stopped |
| `metro` | a dynamic graph with a binding container | the graph that the test creates |
| `kotlin-inject` | a test component that excludes the real class | the tests that create it |
| `none` | a subclass of the hand-written graph | the tests that create it |

`mistakes.py` puts each mistake into the small project, builds it and records what the compiler or
the first screen says. Only a compiler error counts as `compile`; a build that fails without one is
`no result`. For `koin` it also runs `verify()`, the unit test that Koin's docs recommend. `none`
is `n/a` for the duplicates: a second class in the sources is never wired by hand-written code.

The duplicate is a second implementation of an interface, once in the Gradle module of the first one
and once in a feature module. For both Koin variants each runs a second time with
`allowOverride(false)`. What Koin 4.2.2 does, from its source:

- A `module { }` keeps its definitions in a map by type and qualifier. In one module the second
  definition replaces the first while the module is built (`Module.saveMapping`), so there is
  nothing left to refuse when Koin starts: `allowOverride(false)` does not see it.
- Across modules `InstanceRegistry.saveMapping` meets the key again while it loads the modules. By
  default it logs a warning and takes the last one. With `allowOverride(false)` it throws
  `DefinitionOverrideException` at start.
- With `startKoin<App> { allowOverride(false) }` of the compiler plugin 1.3.0-Beta1 it finds neither.
  The plugin turns the call into `startKoinWith`, which calls `modules(...)` first and the block of
  the app after it, so the setting comes when everything is loaded. Other ways to start Koin and
  other versions of the plugin were not tried.

## Where the comparison can be unfair

- The classes have almost no code, so DI is a much larger share of compilation, size and start-up
  than in a real app. Read differences to `none`, not ratios.
- Dagger and kotlin-inject have no ViewModel support of their own for this case. Each screen gets a
  factory from `MainActivity`, which costs them a line per ViewModel in the component. A
  multibinding map is another way, with different costs.
- `ioc` is built from source as an included build. The other plugins are downloaded jars. Its
  plugin is built in the first build and configured in every build.
- `koin` resolves at run time: no graph work at build time, and it pays at start-up.
- `koin-annotations` runs a beta plugin.
- `ioc` and `hilt` replace an implementation by a fake for many tests at once, see the table above.
  With `ioc` this also changes `GraphTest`, which then fails once the fake is added.
- The `dagger` and `hilt` fake counts a change of the production code, the other variants do not
  need one.
- Line counts depend on the layout that the generator writes: an annotation per line, parameters on
  one line when they fit, `@Inject constructor` on the class line.
- `startup.py` compiles the whole app ahead of time, except with `--compile install`, and ships no
  baseline profile of its own.
- The published start-up numbers were measured with `--compile install`, because some phones refuse
  the compile command. Those apps are not fully compiled ahead of time, so expect higher times than
  with `speed`.
- The code in an APK grows in steps of 16 KB. A small difference shows only in the dex size.
