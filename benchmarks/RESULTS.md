# Results

Written by `python3 tables.py results/*.jsonl`. What the numbers mean and where they can be unfair:
[README.md](README.md). The summary: [Compared with other DI frameworks](../README.md#compared-with-other-di-frameworks).

Builds and sizes: 28 to 31 December 2026, Apple M5 Max with 18 cores and 48 GB, macOS 27.2.1, JDK 21.
Start-up: ASUS AI2205, Android 15, `--compile install`: the apps are as the system installed them,
not fully compiled ahead of time. The step `graph` takes about 24 ms on this phone even in `none`,
compare the differences.

The names in brackets are commits. `8694084`, squashed into `master`, is the code of version 2.0. With
it the builds of `ioc` and `none` in `medium` and `large` and the size of `medium` were measured
again. `e3d3e6c` is the code before the `injectXxx` functions: the builds of `ioc` and `none` at depth
5 and 30, their size in `small` and `large`, and the start-up of all variants. The other builds and
sizes are those of `f29c3ff`. In the builds of `8694084` and `e3d3e6c` other
programs used the machine from time to time. A run counts if the processor was less than 15% busy
before it, load that came during a run is not noticed. At depth 30 it slowed several runs of `ioc`
and `none`, up to 44 s, so the medians there are less certain. The runs made while the laptop was
closed and asleep, 13 and all of `ioc`, were chosen by their time, taken out and repeated.

### Generated graph, ioc 0.2 (f29c3ff)

| project | injectable classes | edges | module dependencies | singletons | depth, max | depth, median screen | classes reachable, median screen (max) | non-singletons created, median screen (max) | first screen: depth / reachable / created |
|---|---|---|---|---|---|---|---|---|---|
| small | 100 | 204 | 33 | 43 | 15 | 14.5 | 76 (82) | 65 (72) | 15 / 79 / 66 |
| medium, depth 5 | 600 | 1368 | 142 | 235 | 5 | 5.0 | 116.5 (128) | 96 (138) | 5 / 97 / 86 |
| medium | 600 | 1297 | 133 | 235 | 15 | 14.0 | 202.5 (251) | 205.5 (275) | 15 / 197 / 202 |
| medium, depth 30 | 600 | 1283 | 134 | 235 | 30 | 23.5 | 239 (347) | 265 (458) | 30 / 223 / 261 |
| large | 3000 | 6569 | 505 | 1108 | 15 | 13 | 465 (608) | 434 (666) | 15 / 401 / 456 |

### Build, medium, depth 5, seconds: median (min-max), valid runs, ioc 0.2 (e3d3e6c), 0.2 (f29c3ff)

| scenario | none | ioc | dagger | hilt | koin | koin-annotations | metro | kotlin-inject |
|---|---|---|---|---|---|---|---|---|
| clean | 3.3 (2.9-3.8), n=10 | 3.5 (3.2-4.0), n=10 | 8.0 (6.0-9.2), n=10 | 9.0 (8.6-9.4), n=10 | 3.6 (3.1-3.9), n=10 | 3.5 (3.1-4.0), n=10 | 4.6 (4.5-5.3), n=10 | 4.4 (3.4-4.9), n=10 |
| constructor-parameter | 1.2 (1.0-1.4), n=10 | 1.2 (1.1-1.7), n=10 | 2.7 (2.4-2.8), n=10 | 2.5 (2.3-3.4), n=10 | 0.8 (0.8-1.0), n=10 | 1.1 (1.0-1.2), n=10 | 1.4 (1.4-1.7), n=10 | 1.6 (1.3-1.8), n=10 |

- hilt constructor-parameter: 1 of 11 runs failed a check, not counted

### Task time, medium, depth 5, seconds summed over modules: median, ioc 0.2 (e3d3e6c), 0.2 (f29c3ff)

| scenario | tasks | none | ioc | dagger | hilt | koin | koin-annotations | metro | kotlin-inject |
|---|---|---|---|---|---|---|---|---|---|
| clean | DI tasks | 0.0 | 0.1 | 11.7 | 12.8 | 0.0 | 0.0 | 0.0 | 3.0 |
| clean | Kotlin compile | 5.6 | 5.6 | 5.7 | 5.9 | 5.8 | 6.4 | 9.8 | 5.0 |
| clean | Java compile | 0.0 | 0.0 | 2.1 | 2.0 | 0.0 | 0.0 | 0.0 | 0.0 |
| clean | dexing | 1.8 | 1.8 | 1.8 | 2.1 | 1.7 | 1.7 | 1.6 | 1.7 |
| constructor-parameter | DI tasks | 0.0 | 0.0 | 1.4 | 1.4 | 0.0 | 0.0 | 0.0 | 0.4 |
| constructor-parameter | Kotlin compile | 0.6 | 0.5 | 0.3 | 0.2 | 0.2 | 0.4 | 0.7 | 0.4 |
| constructor-parameter | Java compile | 0.0 | 0.0 | 0.1 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 |
| constructor-parameter | dexing | 0.1 | 0.1 | 0.1 | 0.1 | 0.0 | 0.0 | 0.1 | 0.1 |

### Build, medium, seconds: median (min-max), valid runs, ioc 0.2 (f29c3ff), 2.0 (8694084)

| scenario | none | ioc | dagger | hilt | koin | koin-annotations | metro | kotlin-inject |
|---|---|---|---|---|---|---|---|---|
| clean | 3.7 (2.9-6.7), n=10 | 3.8 (3.1-7.6), n=10 | 8.3 (6.5-9.1), n=10 | 9.2 (8.9-9.7), n=10 | 3.7 (3.3-3.9), n=10 | 3.5 (3.3-4.1), n=10 | 5.1 (4.7-5.3), n=10 | 4.8 (3.6-5.5), n=10 |
| no-change | 0.5 (0.5-0.7), n=10 | 0.7 (0.6-1.0), n=10 | 0.8 (0.7-0.8), n=10 | 0.8 (0.7-0.9), n=10 | 0.6 (0.5-0.6), n=10 | 0.9 (0.8-0.9), n=10 | 0.6 (0.5-0.8), n=10 | 0.6 (0.5-0.8), n=10 |
| private-body | 0.6 (0.6-1.0), n=10 | 0.8 (0.8-1.3), n=10 | 1.2 (1.1-1.3), n=10 | 1.2 (1.1-1.4), n=10 | 0.7 (0.6-0.8), n=10 | 1.1 (1.0-1.3), n=10 | 0.9 (0.9-1.1), n=10 | 0.8 (0.6-0.8), n=10 |
| new-public-class | 0.6 (0.6-1.0), n=10 | 0.8 (0.8-1.5), n=10 | 0.8 (0.8-1.0), n=10 | 0.9 (0.8-1.0), n=10 | 0.7 (0.6-0.7), n=10 | 1.0 (1.0-1.1), n=10 | 0.9 (0.8-0.9), n=10 | 1.1 (0.9-1.2), n=10 |
| constructor-parameter | 1.1 (0.9-2.0), n=10 | 1.2 (1.1-1.8), n=10 | 2.5 (2.2-2.8), n=10 | 2.5 (2.3-2.7), n=10 | 0.8 (0.7-1.0), n=10 | 1.0 (0.9-1.2), n=10 | 1.5 (1.5-1.8), n=10 | 1.4 (1.3-1.5), n=10 |
| new-dependency | 1.2 (1.0-2.0), n=10 | 1.7 (1.4-2.9), n=10 | 2.3 (2.2-2.4), n=10 | 2.6 (2.5-2.8), n=10 | 0.8 (0.8-0.9), n=10 | 1.0 (1.0-1.2), n=10 | 1.3 (1.3-1.5), n=10 | 1.5 (1.4-1.6), n=10 |

- none clean: 8 of 18 runs on a loaded machine, not counted
- ioc clean: 19 of 29 runs on a loaded machine, not counted
- none no-change: 7 of 17 runs on a loaded machine, not counted
- ioc no-change: 13 of 23 runs on a loaded machine, not counted
- koin-annotations no-change: compiles again with nothing changed: :app:compileDebugKotlin
- none private-body: 10 of 20 runs on a loaded machine, not counted
- ioc private-body: 12 of 22 runs on a loaded machine, not counted
- none new-public-class: 4 of 14 runs on a loaded machine, not counted
- ioc new-public-class: 12 of 22 runs on a loaded machine, not counted
- none constructor-parameter: 9 of 19 runs on a loaded machine, not counted
- ioc constructor-parameter: 16 of 26 runs on a loaded machine, not counted
- none new-dependency: 8 of 18 runs on a loaded machine, not counted
- ioc new-dependency: 15 of 25 runs on a loaded machine, not counted

### Task time, medium, seconds summed over modules: median, ioc 0.2 (f29c3ff), 2.0 (8694084)

| scenario | tasks | none | ioc | dagger | hilt | koin | koin-annotations | metro | kotlin-inject |
|---|---|---|---|---|---|---|---|---|---|
| clean | DI tasks | 0.0 | 0.8 | 11.9 | 13.6 | 0.0 | 0.0 | 0.0 | 3.3 |
| clean | Kotlin compile | 5.7 | 5.9 | 5.9 | 5.9 | 6.2 | 6.6 | 10.7 | 5.6 |
| clean | Java compile | 0.0 | 0.0 | 2.0 | 2.1 | 0.0 | 0.0 | 0.0 | 0.0 |
| clean | dexing | 2.0 | 1.6 | 2.0 | 2.2 | 1.7 | 1.7 | 1.8 | 1.8 |
| no-change | DI tasks | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 |
| no-change | Kotlin compile | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.3 | 0.0 | 0.0 |
| no-change | Java compile | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 |
| no-change | dexing | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 |
| private-body | DI tasks | 0.0 | 0.1 | 0.4 | 0.4 | 0.0 | 0.0 | 0.0 | 0.1 |
| private-body | Kotlin compile | 0.1 | 0.1 | 0.1 | 0.1 | 0.1 | 0.5 | 0.3 | 0.1 |
| private-body | Java compile | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 |
| private-body | dexing | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 |
| new-public-class | DI tasks | 0.0 | 0.1 | 0.1 | 0.2 | 0.0 | 0.0 | 0.0 | 0.5 |
| new-public-class | Kotlin compile | 0.1 | 0.1 | 0.1 | 0.1 | 0.1 | 0.5 | 0.3 | 0.1 |
| new-public-class | Java compile | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 |
| new-public-class | dexing | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 |
| constructor-parameter | DI tasks | 0.0 | 0.1 | 1.4 | 1.6 | 0.0 | 0.0 | 0.0 | 0.4 |
| constructor-parameter | Kotlin compile | 0.5 | 0.5 | 0.3 | 0.2 | 0.2 | 0.5 | 1.0 | 0.4 |
| constructor-parameter | Java compile | 0.0 | 0.0 | 0.1 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 |
| constructor-parameter | dexing | 0.1 | 0.1 | 0.1 | 0.1 | 0.0 | 0.0 | 0.1 | 0.1 |
| new-dependency | DI tasks | 0.0 | 0.3 | 1.2 | 1.7 | 0.0 | 0.0 | 0.0 | 0.4 |
| new-dependency | Kotlin compile | 0.6 | 0.6 | 0.3 | 0.2 | 0.3 | 0.5 | 0.7 | 0.5 |
| new-dependency | Java compile | 0.0 | 0.0 | 0.2 | 0.1 | 0.0 | 0.0 | 0.0 | 0.0 |
| new-dependency | dexing | 0.1 | 0.1 | 0.1 | 0.1 | 0.0 | 0.0 | 0.1 | 0.1 |

### Build, medium, depth 30, seconds: median (min-max), valid runs, ioc 0.2 (e3d3e6c), 0.2 (f29c3ff)

| scenario | none | ioc | dagger | hilt | koin | koin-annotations | metro | kotlin-inject |
|---|---|---|---|---|---|---|---|---|
| clean | 3.3 (2.9-9.5), n=10 | 4.0 (3.1-44.2), n=10 | 8.3 (7.2-8.7), n=10 | 9.0 (8.5-9.4), n=10 | 3.5 (3.2-3.6), n=10 | 3.5 (3.2-3.9), n=10 | 4.7 (4.5-5.3), n=10 | 4.4 (3.7-5.0), n=10 |
| constructor-parameter | 1.1 (0.9-8.3), n=10 | 1.4 (1.1-11.5), n=10 | 2.7 (2.5-2.8), n=10 | 2.5 (2.4-3.4), n=10 | 0.9 (0.8-0.9), n=10 | 1.1 (1.1-1.3), n=10 | 1.7 (1.5-1.8), n=10 | 1.7 (1.5-1.8), n=10 |

- none clean: 8 of 18 runs on a loaded machine, not counted
- ioc clean: 10 of 20 runs on a loaded machine, not counted
- none constructor-parameter: 8 of 18 runs on a loaded machine, not counted
- ioc constructor-parameter: 6 of 16 runs on a loaded machine, not counted
- hilt constructor-parameter: 1 of 11 runs failed a check, not counted

### Task time, medium, depth 30, seconds summed over modules: median, ioc 0.2 (e3d3e6c), 0.2 (f29c3ff)

| scenario | tasks | none | ioc | dagger | hilt | koin | koin-annotations | metro | kotlin-inject |
|---|---|---|---|---|---|---|---|---|---|
| clean | DI tasks | 0.0 | 0.1 | 11.2 | 12.8 | 0.0 | 0.0 | 0.0 | 2.7 |
| clean | Kotlin compile | 5.3 | 6.7 | 5.9 | 5.7 | 5.6 | 6.3 | 9.9 | 5.1 |
| clean | Java compile | 0.0 | 0.0 | 2.0 | 2.0 | 0.0 | 0.0 | 0.0 | 0.0 |
| clean | dexing | 1.6 | 1.8 | 1.8 | 2.1 | 1.6 | 1.7 | 1.6 | 1.7 |
| constructor-parameter | DI tasks | 0.0 | 0.0 | 1.3 | 1.4 | 0.0 | 0.0 | 0.0 | 0.5 |
| constructor-parameter | Kotlin compile | 0.5 | 0.5 | 0.3 | 0.2 | 0.2 | 0.4 | 1.0 | 0.4 |
| constructor-parameter | Java compile | 0.0 | 0.0 | 0.1 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 |
| constructor-parameter | dexing | 0.1 | 0.1 | 0.1 | 0.1 | 0.0 | 0.0 | 0.1 | 0.1 |

### Build, large, seconds: median (min-max), valid runs, ioc 0.2 (f29c3ff), 2.0 (8694084)

| scenario | none | ioc | dagger | hilt | koin | koin-annotations | metro | kotlin-inject |
|---|---|---|---|---|---|---|---|---|
| clean | 8.9 (8.8-11.3), n=5 | 9.2 (8.3-10.7), n=5 | 21.0 (20.6-22.6), n=5 | 22.0 (21.0-22.9), n=5 | 10.0 (8.9-10.6), n=5 | 9.6 (9.0-11.5), n=5 | 14.3 (13.3-14.7), n=5 | 12.0 (11.7-13.1), n=5 |
| no-change | 0.6 (0.6-0.8), n=5 | 0.9 (0.8-1.2), n=5 | 1.2 (1.1-1.3), n=5 | 1.2 (1.2-1.3), n=5 | 0.8 (0.7-0.9), n=5 | 1.4 (1.3-1.9), n=5 | 0.8 (0.8-0.8), n=5 | 1.1 (1.0-1.1), n=5 |
| private-body | 0.8 (0.7-0.9), n=5 | 1.1 (1.0-1.4), n=5 | 1.6 (1.4-1.8), n=5 | 2.5 (1.7-2.9), n=5 | 1.0 (0.8-1.0), n=5 | 1.7 (1.6-1.9), n=5 | 1.2 (1.1-1.2), n=5 | 1.1 (1.0-1.1), n=5 |
| new-public-class | 0.8 (0.7-0.8), n=5 | 1.1 (1.1-1.1), n=5 | 1.1 (1.0-1.2), n=5 | 1.2 (1.0-1.3), n=5 | 0.9 (0.8-1.0), n=5 | 1.6 (1.5-1.7), n=5 | 1.1 (1.1-1.1), n=5 | 1.8 (1.8-2.0), n=5 |
| constructor-parameter | 3.1 (3.0-3.5), n=5 | 2.4 (2.3-2.7), n=5 | 4.8 (4.5-6.0), n=5 | 4.3 (4.0-5.1), n=5 | 1.0 (1.0-1.2), n=5 | 1.6 (1.5-1.7), n=5 | 2.6 (2.5-2.7), n=5 | 3.5 (3.3-4.0), n=5 |
| new-dependency | 3.2 (3.1-3.3), n=5 | 2.8 (2.5-2.9), n=5 | 4.8 (4.3-4.9), n=5 | 4.1 (3.9-4.4), n=5 | 1.1 (1.0-1.3), n=5 | 1.6 (1.5-1.8), n=5 | 2.3 (2.2-2.7), n=5 | 3.5 (3.4-3.9), n=5 |

- none clean: 2 of 7 runs on a loaded machine, not counted
- none no-change: 1 of 6 runs on a loaded machine, not counted
- ioc no-change: 4 of 9 runs on a loaded machine, not counted
- koin-annotations no-change: compiles again with nothing changed: :app:compileDebugKotlin
- ioc private-body: 4 of 9 runs on a loaded machine, not counted
- ioc new-public-class: 1 of 6 runs on a loaded machine, not counted
- hilt new-public-class: 1 of 6 runs on a loaded machine, not counted
- ioc new-dependency: 1 of 6 runs on a loaded machine, not counted

### Task time, large, seconds summed over modules: median, ioc 0.2 (f29c3ff), 2.0 (8694084)

| scenario | tasks | none | ioc | dagger | hilt | koin | koin-annotations | metro | kotlin-inject |
|---|---|---|---|---|---|---|---|---|---|
| clean | DI tasks | 0.0 | 3.0 | 32.1 | 33.4 | 0.0 | 0.0 | 0.0 | 8.7 |
| clean | Kotlin compile | 22.2 | 20.7 | 22.6 | 21.3 | 24.4 | 25.9 | 40.9 | 23.0 |
| clean | Java compile | 0.1 | 0.1 | 6.1 | 5.9 | 0.1 | 0.1 | 0.2 | 0.1 |
| clean | dexing | 2.2 | 2.3 | 2.4 | 2.5 | 2.1 | 2.0 | 2.2 | 2.5 |
| no-change | DI tasks | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 |
| no-change | Kotlin compile | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.7 | 0.0 | 0.0 |
| no-change | Java compile | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 |
| no-change | dexing | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 |
| private-body | DI tasks | 0.0 | 0.2 | 0.6 | 1.4 | 0.0 | 0.0 | 0.0 | 0.1 |
| private-body | Kotlin compile | 0.1 | 0.1 | 0.1 | 0.2 | 0.1 | 1.0 | 0.3 | 0.1 |
| private-body | Java compile | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 |
| private-body | dexing | 0.1 | 0.1 | 0.1 | 0.2 | 0.1 | 0.1 | 0.1 | 0.1 |
| new-public-class | DI tasks | 0.0 | 0.3 | 0.2 | 0.2 | 0.0 | 0.0 | 0.0 | 0.9 |
| new-public-class | Kotlin compile | 0.1 | 0.2 | 0.1 | 0.1 | 0.1 | 0.9 | 0.4 | 0.1 |
| new-public-class | Java compile | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 |
| new-public-class | dexing | 0.1 | 0.1 | 0.1 | 0.1 | 0.1 | 0.1 | 0.1 | 0.1 |
| constructor-parameter | DI tasks | 0.0 | 0.2 | 3.1 | 2.9 | 0.0 | 0.0 | 0.0 | 0.9 |
| constructor-parameter | Kotlin compile | 2.2 | 1.2 | 0.4 | 0.2 | 0.2 | 0.9 | 1.8 | 1.6 |
| constructor-parameter | Java compile | 0.0 | 0.0 | 0.5 | 0.1 | 0.0 | 0.0 | 0.0 | 0.0 |
| constructor-parameter | dexing | 0.3 | 0.3 | 0.3 | 0.3 | 0.1 | 0.1 | 0.2 | 0.3 |
| new-dependency | DI tasks | 0.0 | 0.4 | 3.0 | 2.8 | 0.0 | 0.0 | 0.0 | 0.9 |
| new-dependency | Kotlin compile | 2.3 | 1.4 | 0.4 | 0.2 | 0.3 | 0.9 | 1.6 | 1.6 |
| new-dependency | Java compile | 0.0 | 0.0 | 0.4 | 0.1 | 0.0 | 0.0 | 0.0 | 0.0 |
| new-dependency | dexing | 0.3 | 0.3 | 0.2 | 0.3 | 0.1 | 0.1 | 0.2 | 0.3 |

### Cold start, medium, depth 5, ms: median (min-max), ioc 0.2 (e3d3e6c)

| variant | am start TotalTime | Application.onCreate | activity super.onCreate | ViewModel factory | first ViewModel | these four, without Compose | onCreate + activity to ViewModel, difference to none | valid runs |
|---|---|---|---|---|---|---|---|---|
| none | 146 (131-154) | 23.75 (23.30-25.43) | 0.29 (0.21-1.60) | 0.09 (0.06-0.40) | 0.37 (0.28-0.54) | 24.56 (23.92-26.19) | - | 30 |
| ioc | 146 (134-156) | 23.65 (23.19-25.39) | 0.30 (0.21-0.51) | 0.12 (0.08-1.29) | 0.33 (0.28-0.53) | 24.52 (24.03-26.48) | -0.82 (-13.16-8.89) | 30 |
| dagger | 146 (131-151) | 23.73 (23.41-24.79) | 0.28 (0.21-0.58) | 0.12 (0.07-0.18) | 0.41 (0.28-0.52) | 24.53 (24.19-25.37) | -0.41 (-7.94-8.28) | 30 |
| hilt | 145 (133-161) | 23.56 (23.28-25.80) | 1.15 (0.80-1.44) | 0.12 (0.09-0.20) | 0.43 (0.33-0.62) | 25.18 (24.63-27.83) | 0.31 (-8.01-9.76) | 30 |
| koin | 152 (139-162) | 28.87 (28.36-29.96) | 0.31 (0.21-0.51) | 0.08 (0.06-0.14) | 0.90 (0.71-1.40) | 30.17 (29.67-31.04) | 4.93 (-4.63-13.56) | 30 |
| koin-annotations | 152 (138-164) | 29.59 (29.16-30.95) | 0.26 (0.19-0.41) | 0.07 (0.05-0.15) | 0.94 (0.88-1.60) | 31.04 (30.41-32.31) | 5.69 (-2.36-12.49) | 30 |
| metro | 146 (131-163) | 24.59 (24.23-25.01) | 0.29 (0.21-0.64) | 0.12 (0.09-0.27) | 0.39 (0.27-0.52) | 25.41 (24.87-26.26) | 0.71 (-9.44-7.74) | 30 |
| kotlin-inject | 143 (130-157) | 23.88 (23.38-26.31) | 0.30 (0.23-0.56) | 0.07 (0.06-0.32) | 0.40 (0.36-0.67) | 24.84 (24.04-27.08) | -1.23 (-11.03-7.09) | 30 |

### Cold start, medium, ms: median (min-max), ioc 0.2 (e3d3e6c)

| variant | am start TotalTime | Application.onCreate | activity super.onCreate | ViewModel factory | first ViewModel | these four, without Compose | onCreate + activity to ViewModel, difference to none | valid runs |
|---|---|---|---|---|---|---|---|---|
| none | 145 (134-165) | 23.80 (23.28-28.27) | 0.33 (0.21-0.86) | 0.10 (0.06-0.17) | 0.67 (0.47-0.91) | 24.91 (24.33-29.45) | - | 30 |
| ioc | 146 (133-160) | 23.48 (23.05-28.77) | 0.28 (0.21-0.72) | 0.15 (0.09-0.33) | 0.52 (0.34-0.72) | 24.49 (23.79-29.62) | 0.83 (-9.89-11.34) | 30 |
| dagger | 147 (133-176) | 23.66 (23.38-25.57) | 0.32 (0.23-0.43) | 0.10 (0.06-0.15) | 0.68 (0.47-0.83) | 24.75 (24.21-26.67) | 0.53 (-12.98-18.28) | 30 |
| hilt | 146 (129-200) | 23.47 (22.96-36.65) | 1.05 (0.75-2.99) | 0.14 (0.09-0.22) | 0.74 (0.51-1.85) | 25.33 (24.77-38.86) | 0.46 (-8.17-21.86) | 30 |
| koin | 152 (144-161) | 28.73 (28.29-30.35) | 0.31 (0.21-0.51) | 0.09 (0.06-0.14) | 2.12 (1.45-2.54) | 31.13 (30.13-33.06) | 5.52 (-8.52-15.80) | 30 |
| koin-annotations | 153 (143-201) | 29.65 (29.27-41.69) | 0.27 (0.21-0.45) | 0.08 (0.06-0.13) | 2.49 (1.64-2.84) | 32.56 (31.52-44.40) | 8.16 (-2.88-21.58) | 30 |
| metro | 148 (135-211) | 24.69 (24.28-32.16) | 0.28 (0.20-0.91) | 0.14 (0.08-1.19) | 0.69 (0.47-0.94) | 25.81 (25.13-33.01) | 1.71 (-5.94-11.14) | 30 |
| kotlin-inject | 148 (130-170) | 23.84 (23.41-38.12) | 0.33 (0.23-0.71) | 0.08 (0.05-0.25) | 0.96 (0.61-1.11) | 25.26 (24.45-39.72) | 1.25 (-7.20-15.04) | 30 |

### Cold start, medium, depth 30, ms: median (min-max), ioc 0.2 (e3d3e6c)

| variant | am start TotalTime | Application.onCreate | activity super.onCreate | ViewModel factory | first ViewModel | these four, without Compose | onCreate + activity to ViewModel, difference to none | valid runs |
|---|---|---|---|---|---|---|---|---|
| none | 148 (133-158) | 23.88 (23.51-25.43) | 0.27 (0.20-0.54) | 0.09 (0.06-0.16) | 0.83 (0.54-1.03) | 25.05 (24.46-26.58) | - | 30 |
| ioc | 147 (137-155) | 23.68 (23.28-26.07) | 0.29 (0.21-0.45) | 0.12 (0.08-0.33) | 0.57 (0.38-0.70) | 24.63 (24.25-26.81) | 0.41 (-8.70-7.64) | 30 |
| dagger | 146 (134-155) | 23.96 (23.48-26.27) | 0.27 (0.21-0.56) | 0.07 (0.06-0.16) | 0.75 (0.54-0.93) | 25.05 (24.46-27.10) | -0.85 (-11.56-5.33) | 30 |
| hilt | 148 (138-160) | 23.57 (23.10-31.07) | 1.18 (0.78-2.27) | 0.16 (0.10-0.24) | 0.78 (0.60-1.12) | 25.72 (24.63-33.52) | -0.33 (-11.87-16.36) | 30 |
| koin | 154 (146-173) | 28.76 (28.40-31.12) | 0.31 (0.22-0.94) | 0.08 (0.06-0.16) | 2.85 (2.00-3.52) | 32.04 (30.93-33.48) | 5.53 (-6.01-14.80) | 30 |
| koin-annotations | 153 (143-165) | 29.53 (29.13-30.93) | 0.31 (0.20-0.46) | 0.09 (0.06-0.13) | 3.04 (2.02-3.48) | 32.79 (31.71-34.17) | 6.86 (0.05-16.32) | 30 |
| metro | 150 (144-156) | 24.66 (24.33-25.89) | 0.33 (0.21-0.52) | 0.19 (0.12-0.28) | 0.85 (0.55-1.00) | 26.02 (25.37-27.22) | 1.39 (-6.81-10.60) | 30 |
| kotlin-inject | 146 (140-156) | 23.81 (23.51-25.35) | 0.32 (0.22-1.01) | 0.07 (0.06-0.15) | 1.06 (0.71-1.27) | 25.20 (24.65-26.78) | -0.45 (-7.31-7.44) | 30 |

### Release with R8, small, bytes and counts (difference to none), ioc 0.2 (e3d3e6c), 0.2 (f29c3ff)

| variant | dex | APK | method ids | classes |
|---|---|---|---|---|
| none | 1103272 | 1186180 | 8171 | 1334 |
| ioc | 1105352 (+2080) | 1186180 (+0) | 8211 (+40) | 1295 (-39) |
| dagger | 1103532 (+260) | 1186971 (+791) | 8174 (+3) | 1338 (+4) |
| hilt | 1110696 (+7424) | 1192891 (+6711) | 8232 (+61) | 1363 (+29) |
| koin | 1350660 (+247388) | 1680327 (+494147) | 10355 (+2184) | 1635 (+301) |
| koin-annotations | 1348384 (+245112) | 1680335 (+494155) | 10352 (+2181) | 1630 (+296) |
| metro | 1113848 (+10576) | 1208472 (+22292) | 8253 (+82) | 1356 (+22) |
| kotlin-inject | 1105548 (+2276) | 1186184 (+4) | 8189 (+18) | 1336 (+2) |

### Release with R8, medium, bytes and counts (difference to none), ioc 0.2 (f29c3ff), 2.0 (8694084)

| variant | dex | APK | method ids | classes |
|---|---|---|---|---|
| none | 1144400 | 1202564 | 8245 | 1533 |
| ioc | 1151600 (+7200) | 1202564 (+0) | 8393 (+148) | 1310 (-223) |
| dagger | 1144000 (-400) | 1203355 (+791) | 8217 (-28) | 1536 (+3) |
| hilt | 1150132 (+5732) | 1209275 (+6711) | 8270 (+25) | 1554 (+21) |
| koin | 1460244 (+315844) | 1713095 (+510531) | 10430 (+2185) | 2236 (+703) |
| koin-annotations | 1445796 (+301396) | 1696719 (+494155) | 10429 (+2184) | 2230 (+697) |
| metro | 1188868 (+44468) | 1224856 (+22292) | 8412 (+167) | 1614 (+81) |
| kotlin-inject | 1151544 (+7144) | 1202568 (+4) | 8301 (+56) | 1541 (+8) |

### Release with R8, large, bytes and counts (difference to none), ioc 0.2 (e3d3e6c), 0.2 (f29c3ff)

| variant | dex | APK | method ids | classes |
|---|---|---|---|---|
| none | 1342840 | 1268106 | 8640 | 2443 |
| ioc | 1366240 (+23400) | 1268100 (-6) | 9223 (+583) | 1371 (-1072) |
| dagger | 1340272 (-2568) | 1268897 (+791) | 8552 (-88) | 2450 (+7) |
| hilt | 1340004 (-2836) | 1258433 (-9673) | 8592 (-48) | 2445 (+2) |
| koin | 1970892 (+628052) | 1844173 (+576067) | 10765 (+2125) | 5104 (+2661) |
| koin-annotations | 1901004 (+558164) | 1811413 (+543307) | 10719 (+2079) | 5094 (+2651) |
| metro | 1585260 (+242420) | 1355934 (+87828) | 9978 (+1338) | 2863 (+420) |
| kotlin-inject | 1374396 (+31556) | 1268110 (+4) | 8843 (+203) | 2469 (+26) |

### DI-only code, small, 100 injectable classes, ioc 0.2 (f29c3ff)

| variant | added or changed lines per class | words added per class | added or changed lines | words added | annotations | per class | DI imports | DI files | Gradle lines | net lines* | per class* |
|---|---|---|---|---|---|---|---|---|---|---|---|
| none | 1.21 | 8.80 | 121 | 880 | 0 | 0.00 | 131 | 1 | 2 | 113 | 1.13 |
| ioc | 0.87 | 1.27 | 87 | 127 | 72 | 0.72 | 79 | 6 | 14 | 72 | 0.72 |
| dagger | 2.64 | 5.75 | 264 | 575 | 211 | 2.11 | 225 | 9 | 25 | 156 | 1.56 |
| hilt | 2.42 | 4.92 | 242 | 492 | 210 | 2.10 | 221 | 8 | 35 | 142 | 1.42 |
| koin | 1.36 | 3.73 | 136 | 373 | 0 | 0.00 | 59 | 6 | 12 | 136 | 1.36 |
| koin-annotations | 1.67 | 2.62 | 167 | 262 | 140 | 1.40 | 156 | 7 | 25 | 151 | 1.51 |
| metro | 2.58 | 5.39 | 258 | 539 | 201 | 2.01 | 279 | 8 | 14 | 234 | 2.34 |
| kotlin-inject | 2.43 | 4.92 | 243 | 492 | 203 | 2.03 | 270 | 8 | 40 | 216 | 2.16 |

\* Net lines depend on the layout that the generator writes.

### DI-only code, medium, 600 injectable classes, ioc 0.2 (f29c3ff)

| variant | added or changed lines per class | words added per class | added or changed lines | words added | annotations | per class | DI imports | DI files | Gradle lines | net lines* | per class* |
|---|---|---|---|---|---|---|---|---|---|---|---|
| none | 1.08 | 8.27 | 646 | 4964 | 0 | 0.00 | 728 | 1 | 2 | 626 | 1.04 |
| ioc | 0.70 | 0.88 | 419 | 528 | 392 | 0.65 | 407 | 13 | 26 | 312 | 0.52 |
| dagger | 2.08 | 4.43 | 1250 | 2657 | 1144 | 1.91 | 1188 | 23 | 61 | 630 | 1.05 |
| hilt | 2.02 | 4.14 | 1212 | 2487 | 1148 | 1.91 | 1183 | 22 | 81 | 612 | 1.02 |
| koin | 1.17 | 3.49 | 700 | 2095 | 0 | 0.00 | 228 | 18 | 29 | 700 | 1.17 |
| koin-annotations | 1.42 | 2.02 | 851 | 1209 | 793 | 1.32 | 822 | 19 | 66 | 742 | 1.24 |
| metro | 1.96 | 3.63 | 1176 | 2179 | 1058 | 1.76 | 1389 | 15 | 31 | 1048 | 1.75 |
| kotlin-inject | 2.00 | 3.53 | 1201 | 2120 | 1117 | 1.86 | 1437 | 15 | 112 | 1064 | 1.77 |

\* Net lines depend on the layout that the generator writes.

### DI-only code, large, 3000 injectable classes, ioc 0.2 (f29c3ff)

| variant | added or changed lines per class | words added per class | added or changed lines | words added | annotations | per class | DI imports | DI files | Gradle lines | net lines* | per class* |
|---|---|---|---|---|---|---|---|---|---|---|---|
| none | 1.05 | 8.15 | 3156 | 24445 | 0 | 0.00 | 3586 | 1 | 2 | 3078 | 1.03 |
| ioc | 0.57 | 0.69 | 1716 | 2058 | 1617 | 0.54 | 1683 | 36 | 73 | 1352 | 0.45 |
| dagger | 1.93 | 4.04 | 5793 | 12107 | 5283 | 1.76 | 5446 | 69 | 202 | 2715 | 0.91 |
| hilt | 1.89 | 3.83 | 5657 | 11498 | 5290 | 1.76 | 5415 | 68 | 270 | 2657 | 0.89 |
| koin | 1.13 | 3.15 | 3384 | 9458 | 0 | 0.00 | 947 | 65 | 100 | 3384 | 1.13 |
| koin-annotations | 1.28 | 1.68 | 3844 | 5051 | 3644 | 1.21 | 3774 | 66 | 231 | 3473 | 1.16 |
| metro | 1.75 | 3.16 | 5256 | 9494 | 4851 | 1.62 | 6343 | 38 | 102 | 4813 | 1.60 |
| kotlin-inject | 1.82 | 3.12 | 5464 | 9368 | 5175 | 1.73 | 6656 | 38 | 394 | 4983 | 1.66 |

\* Net lines depend on the layout that the generator writes.

### Typical changes: files / lines, ioc 0.2 (f29c3ff)

| change | bare | none | ioc | dagger | hilt | koin | koin-annotations | metro | kotlin-inject |
|---|---|---|---|---|---|---|---|---|---|
| add-class | 2 / +21 -2 | 3 / +25 -3 | 2 / +21 -2 | 2 / +22 -2 | 2 / +22 -2 | 3 / +22 -2 | 2 / +23 -2 | 2 / +23 -2 | 2 / +23 -2 |
| add-interface | 3 / +26 -2 | 4 / +31 -3 | 3 / +26 -2 | 4 / +31 -2 | 4 / +31 -2 | 4 / +28 -2 | 3 / +28 -2 | 3 / +29 -2 | 3 / +31 -2 |
| second-implementation | 2 / +20 -2 | 3 / +24 -3 | 3 / +29 -2 | 4 / +33 -2 | 4 / +33 -2 | 4 / +25 -3 | 2 / +25 -2 | 3 / +32 -2 | 3 / +35 -2 |
| runtime-view-model | 3 / +33 -0 | 4 / +38 -0 | 3 / +35 -0 | 4 / +45 -0 | 3 / +47 -0 | 4 / +37 -0 | 3 / +39 -0 | 3 / +52 -0 | 4 / +40 -0 |
| fake-in-test | - | 3 / +44 -0 | 2 / +33 -0 | 8 / +84 -5 | 6 / +78 -4 | 2 / +43 -0 | 2 / +43 -0 | 3 / +53 -0 | 4 / +57 -0 |

### Where a mistake is found, ioc 0.2 (f29c3ff)

| mistake | none | ioc | dagger | hilt | koin | koin-annotations | metro | kotlin-inject |
|---|---|---|---|---|---|---|---|---|
| missing-binding | compile | compile | compile | compile | run time | compile | compile | compile |
| duplicate-in-one-module | n/a | compile | compile | compile | not detected | not detected | compile | compile |
| duplicate-across-modules | n/a | compile | compile | compile | not detected | not detected | compile | compile |
| cycle | run time | compile | compile | compile | run time | compile | compile | compile |
| activity-in-singleton | n/a | compile | compile | compile | run time | run time | compile | compile |
| duplicate-in-one-module, allowOverride(false) | - | - | - | - | not detected | not detected | - | - |
| duplicate-across-modules, allowOverride(false) | - | - | - | - | run time | not detected | - | - |

| variant | mistake | verify() unit test |
|---|---|---|
| koin | missing-binding | fails |
| koin | duplicate-in-one-module | passes |
| koin | duplicate-in-one-module, allowOverride(false) | passes |
| koin | duplicate-across-modules | passes |
| koin | duplicate-across-modules, allowOverride(false) | passes |
| koin | cycle | passes |
| koin | activity-in-singleton | fails |
