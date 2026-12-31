# The context of a screen

```kotlin
class ThemedDialogs(@ScreenContext val context: Context)

class Permissions(private val activity: ComponentActivity)
```

`@ScreenContext` on a `Context` parameter or field gives the context of the screen; `Context`
without it is the application. A parameter of type `Activity`, `ComponentActivity`,
`FragmentActivity` or `AppCompatActivity` gives the activity, without any annotation.

The screen is where the request starts, the classes in between need nothing:

| Request in | Context |
|---|---|
| activity field | the activity |
| fragment field | its `requireContext()` |
| `View` field | the context of the view |
| `inject()` | `LocalContext.current` of that call, a dialog has its own |

A field that needs a screen is created on first read: in `onCreate` / `onAttach` or later. A
fragment attached to a new activity gets a new object. `Lazy<T>` takes the context at `value`.
No default value replaces the context or the activity. To give one in a unit test without
Robolectric: `@Dependency @ScreenContext fun context(): Context`, or a `@Dependency` for the activity.

In an activity, a fragment or a `View` the JVM field of an `@Inject` property is private: Java code
uses the getter (`getDialogs()`). `Context` without `@ScreenContext` is always the application.

A screen object that you pass by hand to a ViewModel, inside a lambda or a data class of a generated function, is not checked.

## Errors

| Message contains | Fix |
|---|---|
| `of a screen` + `keeps it` | Remove `@Singleton` from the named class or function, or keep the ViewModel free of it and pass what it needs from the screen. |
| `of a screen` + `is not an activity, a fragment or a View` | Request it in an activity, a fragment, a View or with `inject()`; take it in a constructor instead of a field of a plain class. Not from an `Application`, `Service`, receiver, provider or test class. |
| `needs android...` + `is not one` / `never` | Extend that class, or request `android.app.Activity`. |
| `has no androidx.compose.ui:ui` | Add that dependency to the module that calls `inject()`. |
| `@ScreenContext needs the type` | Put it on a `Context` only. |

At run time `IllegalStateException`: `it needs a screen and there is none` (read too early or after
detach), `the activity of this screen is` (a view or composable outside an activity, or a narrower
activity type).
