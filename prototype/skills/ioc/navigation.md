# ioc: navigation between Compose screens

Built on Navigation 3. Do not write a `NavDisplay`, a back stack, `NavKey`s, serializer
registration or a ViewModel factory.

```kotlin
@Serializable
data object UserList : Route

@Serializable
data class UserDetails(val userId: String) : Route

class UserDetailsViewModel(val route: UserDetails, private val repo: UserRepo) : ViewModel()

@Screen
@Composable
fun UserDetailsScreen(
    route: UserDetails,
    model: UserDetailsViewModel = inject(),
    navigator: Navigator = inject()
) {
    Button(onClick = { navigator.open(UserDetails("2")) }) { Text("Next") }
}

setContent { AppNavigation(start = UserList) }
```

`Route`, `Screen`, `Navigator`, `AppNavigation` and `inject` are in `com.ioc`.

## Setup

| Module | Needs |
|---|---|
| Routes | `com.ioc.di`, `org.jetbrains.kotlin.plugin.serialization`, `api("com.ioc:runtime-navigation:2.0")` |
| Screens | `com.ioc.di`, the Compose compiler plugin, the routes module |
| App | a graph, the Compose compiler plugin, the routes module and the screens (directly or not) |

In Kotlin Multiplatform the same code goes to `commonMain`, see [kmp.md](kmp.md).

## Rules

- A route is a public or internal class or object, not generic, not an enum.
- A screen is a public or internal top-level `@Composable` function with one route. The route is
  the parameter of its route class, or `@Screen(Home::class)`. Other parameters need defaults.
- One screen per route, every route class needs one.
- `Navigator`: `open`, `back`, `replace`, `reset`, main thread only. From `inject()` in a
  composable or a ViewModel constructor, nowhere else, never `Lazy`. `back()` on the last screen
  does nothing. `back()` and `replace()` of a screen that is not on top do nothing.
- A ViewModel takes the fields of the route (`class UserViewModel(val userId: String, ...)`, in the
  screen `injectUserViewModel(route.userId)`, see [SKILL.md](SKILL.md#values-of-the-screen)), or the
  whole route by type (`class M(val route: UserDetails, ...)`, `inject()`), not through
  `SavedStateHandle`. Inject it in the screen of that route, never into an activity field.
- Each stack entry has its own ViewModel and `rememberSaveable` state, equal routes too.
- A saved stack that no longer matches the routes starts over at `start`.
- Each call of `AppNavigation` has its own stack.
- In a fragment: `setContentView` in the activity, and
  `ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed` on the `ComposeView`, else screen
  ViewModels are lost on rotation and on the fragment back stack.
- Pass callbacks as ordinary parameters with defaults if you want them.
- No deep links, tabs, dialogs or results between screens yet.

## Test

Call the screen or the ViewModel with your own arguments. A `@Screen` in test sources replaces
the main one of that route, and `AppNavigation` works in `setContent` of a unit test. The test
module of routes declared in tests needs the serialization plugin.

## Errors

| Message contains | Fix |
|---|---|
| `No screen for the route` | Add a `@Screen` function, check that the app depends on its module. |
| `Several screens for the route` | Keep one. |
| `asks for the route` + `but the screen` | Inject the ViewModel of this screen's route. |
| `only a screen has it`, `is only available in` | Take a route or `Navigator` only in a ViewModel constructor that a screen requests. |
| `needs a public or internal route`, `is an enum`, `is generic` | Change the route class. |
| `has no route`, `needs a route class or object`, `has the parameter` | Add the route parameter or `@Screen(X::class)`, give other parameters defaults. |
| `@Screen needs`, `@Screen does not support` | A public or internal top-level `@Composable` function without receiver or type parameters. |
| `is not @Serializable`, `has no serializer` | Add `@Serializable` and the serialization Gradle plugin to the module of the route. |
| `does not support Navigator` | Remove `Lazy`. |
| `AppNavigation() is called in` | A module that is not multiplatform: call it in the module with the graph. |
