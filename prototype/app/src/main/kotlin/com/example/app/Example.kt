package com.example.app

import android.app.Activity

private const val BASICS = "Basics"
private const val ANDROID = "Android"
private const val VIEW_MODEL = "ViewModel"
private const val COMPOSE = "Compose"
private const val SETUP = "Setup"
private const val MULTIPLATFORM = "Multiplatform"

class Example(
    val name: String,
    val topic: String,
    val title: String,
    val summary: String,
    val look: String,
    val activity: Class<out Activity>,
    val code: List<String>,
    val requests: List<String>,
    val events: List<String> = emptyList()
)

val examples = listOf(
    Example(
        name = "interface",
        topic = BASICS,
        title = "Interface and implementation",
        summary = "A field of an interface type gets its only implementation.",
        look = "The screen asks for UserRepo and names no class. The app module cannot even import " +
            "UserRepoImpl: it is in :data, behind the module :wiring. The answer still comes from it.",
        activity = InterfaceActivity::class.java,
        code = listOf("app/InterfaceActivity.kt", "api/UserRepo.kt", "data/UserRepoImpl.kt", "data/Database.kt"),
        requests = listOf("InterfaceActivity.", "UserRepoImpl.")
    ),
    Example(
        name = "chain",
        topic = BASICS,
        title = "Chain of constructors",
        summary = "The parameters of a constructor are created too, down to the last one.",
        look = "Only Coffee is requested. Its Machine, and the Pump and the Heater of the machine, come " +
            "with it. Press the button: all four numbers go up, each object is new.",
        activity = ChainActivity::class.java,
        code = listOf("feature/Coffee.kt", "app/ChainActivity.kt"),
        requests = listOf("CoffeeScreen.", "Coffee.", "Machine.")
    ),
    Example(
        name = "singleton",
        topic = BASICS,
        title = "@Singleton",
        summary = "One object for the whole app, or a new one for each request.",
        look = "Two objects ask for Settings and for Draft. Settings is a @Singleton, so both get the same " +
            "one. Draft is a plain class, so each gets its own. Ask again: only the draft is new.",
        activity = SingletonActivity::class.java,
        code = listOf("feature/Editor.kt", "app/SingletonActivity.kt"),
        requests = listOf("EditorScreen.")
    ),
    Example(
        name = "qualifiers",
        topic = BASICS,
        title = "Qualifiers",
        summary = "Several implementations of one interface, told apart by an annotation or a name.",
        look = "All four fields have the type UserRepo. The annotation on the field chooses the class, so " +
            "each one gives its own answer.",
        activity = QualifiersActivity::class.java,
        code = listOf(
            "app/QualifiersActivity.kt",
            "api/Online.kt",
            "api/Offline.kt",
            "data/UserRepoImpl.kt",
            "data/OnlineUserRepo.kt",
            "data/OfflineUserRepo.kt",
            "data/CacheUserRepo.kt"
        ),
        requests = listOf("QualifiersActivity.", "OnlineUserRepo.", "UserRepoImpl.")
    ),
    Example(
        name = "defaults",
        topic = BASICS,
        title = "Default values",
        summary = "A parameter that the graph knows nothing about keeps its default value.",
        look = "Greeting needs a UserRepo and a word. The repository comes from the graph. Nothing " +
            "provides the word, so it is the default \"Hello\".",
        activity = DefaultsActivity::class.java,
        code = listOf("feature/Greeting.kt", "app/DefaultsActivity.kt"),
        requests = listOf("DefaultsActivity.", "com.example.feature.Greeting.", "UserRepoImpl.")
    ),
    Example(
        name = "providers",
        topic = BASICS,
        title = "@Dependency providers",
        summary = "Your own code gives what the graph cannot create itself.",
        look = "A function runs for every request, so its number goes up. With @Singleton it runs once, so " +
            "its number stays 1. A property gives the same existing object each time.",
        activity = ProvidersActivity::class.java,
        code = listOf("app/Providers.kt", "app/ProvidersActivity.kt"),
        requests = listOf("ProvidedValues.")
    ),
    Example(
        name = "application",
        topic = ANDROID,
        title = "Application context",
        summary = "A Context parameter gets the application, with nothing to set up.",
        look = "AppInfo asks for a Context and gets the application, not this screen. Recreate the screen: " +
            "the activity has a new number, the context stays. The Application class has a field of its " +
            "own, it is filled when the app starts.",
        activity = ApplicationActivity::class.java,
        code = listOf("app/AppInfo.kt", "app/ApplicationActivity.kt", "app/CatalogApp.kt"),
        requests = listOf("ApplicationActivity.", "AppInfo.", "CatalogApp.")
    ),
    Example(
        name = "screen",
        topic = ANDROID,
        title = "Screen context",
        summary = "An object gets the context of the activity, fragment, view or composable that asks.",
        look = "Each dialog button shows the context that its object got, and opens a dialog with it. The " +
            "activity, the fragment and the composable have the same activity, the view has its own themed " +
            "context. Recreate or open the second screen: the numbers are new. \"Finish this screen\" uses " +
            "an object that asks for an Activity, and it closes the screen.",
        activity = ScreenContextActivity::class.java,
        code = listOf(
            "profile/ThemedDialogs.kt",
            "app/ScreenContextActivity.kt",
            "profile/ThemedFragment.kt",
            "profile/ThemedLabel.kt",
            "compose/ThemedPanel.kt"
        ),
        requests = listOf("ScreenContextActivity.", "ScreenFinisher.", "Themed")
    ),
    Example(
        name = "lazy",
        topic = ANDROID,
        title = "Lazy",
        summary = "A slow object is created at its first use, not when the screen opens.",
        look = "The database takes two seconds to create, but the screen opens at once. The first call " +
            "creates it and adds an event below. It is a @Singleton: the next calls, and this screen " +
            "opened again, take no time while the app process lives.",
        activity = LazyActivity::class.java,
        code = listOf("app/LazyActivity.kt", "data/HeavyDatabase.kt"),
        requests = listOf("LazyActivity."),
        events = listOf("HeavyDatabase")
    ),
    Example(
        name = "cycle",
        topic = ANDROID,
        title = "Cycle through Lazy",
        summary = "Two objects that need each other, with Lazy on one side.",
        look = "The player has a playlist, and the playlist has the player. Without Lazy this does not " +
            "compile. Follow the circle: it ends at the same player.",
        activity = CycleActivity::class.java,
        code = listOf("feature/Music.kt", "app/CycleActivity.kt"),
        requests = listOf("MusicScreen.", "Player.", "Playlist.")
    ),
    Example(
        name = "viewmodel",
        topic = VIEW_MODEL,
        title = "ViewModel in an activity",
        summary = "A field gets the ViewModel of the activity, and it survives rotation.",
        look = "Tap a few times, then recreate or rotate the screen. The activity has a new number, the " +
            "ViewModel and the taps stay. The title comes from the intent through SavedStateHandle.",
        activity = ProfileActivity::class.java,
        code = listOf("app/ProfileActivity.kt", "profile/ProfileViewModel.kt"),
        requests = listOf("ProfileActivity.", "ProfileViewModel."),
        events = listOf("ProfileViewModel")
    ),
    Example(
        name = "fragment",
        topic = VIEW_MODEL,
        title = "ViewModel in a fragment",
        summary = "Each fragment has its own ViewModel and can share the one of its activity.",
        look = "The two fragments have their own ViewModels with different numbers. They also share one " +
            "ViewModel, with the same number in both. Recreate: all numbers stay. Remove the second " +
            "fragment: an event below says that its ViewModel is cleared.",
        activity = DetailsActivity::class.java,
        code = listOf(
            "profile/DetailsFragment.kt",
            "profile/DetailsViewModel.kt",
            "profile/VisitHost.kt",
            "app/DetailsActivity.kt"
        ),
        requests = listOf("DetailsActivity.", "DetailsFragment.", "DetailsViewModel."),
        events = listOf("DetailsViewModel cleared")
    ),
    Example(
        name = "view",
        topic = VIEW_MODEL,
        title = "ViewModel in a View",
        summary = "A custom view has a ViewModel of its own.",
        look = "The two equal views have different ViewModels. Recreate: both numbers stay. Remove the " +
            "second player: its ViewModel is cleared. Add it again: it gets a new number.",
        activity = PlayerActivity::class.java,
        code = listOf("profile/PlayerView.kt", "profile/PlayerViewModel.kt", "app/PlayerActivity.kt"),
        requests = listOf("PlayerView.", "PlayerViewModel."),
        events = listOf("PlayerViewModel")
    ),
    Example(
        name = "compose",
        topic = COMPOSE,
        title = "inject() in a composable",
        summary = "A composable takes its dependencies as default values of its parameters.",
        look = "Press the count: the screen is drawn again, the objects stay, and an event below says " +
            "that the report is created only now. Recreate the activity: the ViewModel stays, the " +
            "repository object is new.",
        activity = ComposeActivity::class.java,
        code = listOf(
            "compose/ComposeScreen.kt",
            "compose/CounterViewModel.kt",
            "compose/Report.kt",
            "app/ComposeActivity.kt"
        ),
        requests = listOf("ComposeScreen.", "CounterViewModel."),
        events = listOf("Report")
    ),
    Example(
        name = "keys",
        topic = COMPOSE,
        title = "ViewModel with a value and a key",
        summary = "The screen passes a value to its ViewModel, two keys give two ViewModels.",
        look = "Both sides ask for the same ViewModel class with their own word and key, and get two " +
            "objects. Pass other words: the keys are the same, so the objects and their text stay. The " +
            "value is used only when the ViewModel is created.",
        activity = KeysActivity::class.java,
        code = listOf("compose/KeysScreen.kt", "compose/GreetingViewModel.kt", "app/KeysActivity.kt"),
        requests = listOf("KeyedGreeting.", "GreetingViewModel.")
    ),
    Example(
        name = "navigation",
        topic = COMPOSE,
        title = "Navigation with @Screen",
        summary = "Routes are classes, screens are composables, the graph connects them.",
        look = "Open Alice, then Bob, then go back with the system Back. Each entry has its own ViewModel, " +
            "and an event below says when it is cleared. The screens are in modules that do not know " +
            "each other.",
        activity = NavigationActivity::class.java,
        code = listOf(
            "app/NavigationActivity.kt",
            "routes/Routes.kt",
            "users/UserListScreen.kt",
            "details/UserDetailsScreen.kt"
        ),
        requests = listOf(
            "screen UserList ",
            "screen UserDetails ",
            "UserListScreen.",
            "UserListViewModel.",
            "UserDetailsScreen.",
            "UserDetailsViewModel.",
            "fun screens"
        ),
        events = listOf("UserDetailsViewModel")
    ),
    Example(
        name = "posts",
        topic = COMPOSE,
        title = "ViewModel with arguments",
        summary = "A generated function takes the values of the screen, the graph gives the rest.",
        look = "Open a post, like it, then open the other one and go back. Each screen has its own " +
            "ViewModel with the arguments of its route. The repository and SavedStateHandle come from the graph. " +
            "Write a comment: the draft is a data class, so the screen passes it too.",
        activity = PostsActivity::class.java,
        code = listOf(
            "app/PostsActivity.kt",
            "posts/Routes.kt",
            "posts/PostListScreen.kt",
            "posts/PostDetailsScreen.kt",
            "posts/PostDetailsViewModel.kt",
            "posts/CommentForm.kt",
            "posts/CommentViewModel.kt",
            "posts/PostRepository.kt"
        ),
        requests = listOf(
            "screen PostList ",
            "screen PostDetails ",
            "PostListScreen.",
            "PostDetailsScreen.",
            "PostDetailsViewModel.",
            "CommentForm.",
            "CommentViewModel.",
            "fun screens"
        )
    ),
    Example(
        name = "retrofit",
        topic = SETUP,
        title = "Retrofit and build types",
        summary = "Each build type has its own addresses, without a config class.",
        look = "The addresses are written in the source folder of the build type. Install the debug, " +
            "staging and release builds: this screen shows other addresses in each.",
        activity = RetrofitActivity::class.java,
        code = listOf("app/Addresses.kt", "network/Network.kt", "app/RetrofitActivity.kt"),
        requests = listOf("RetrofitActivity.", "retrofit.", "uploadRetrofit.")
    ),
    Example(
        name = "kmp",
        topic = MULTIPLATFORM,
        title = "Kotlin Multiplatform",
        summary = "Common code gets the implementation of the platform it runs on.",
        look = "Greeting is common code and asks for a DeviceName. This app has the Android one, so the text " +
            "says Android. The desktop and iOS apps run the same class with their own.",
        activity = KmpActivity::class.java,
        code = listOf("kmp-shared/Greeting.kt", "kmp-shared/AndroidDeviceName.kt", "app/KmpActivity.kt"),
        requests = listOf("com.example.kmp.shared.Greeting.")
    ),
    Example(
        name = "cmp",
        topic = MULTIPLATFORM,
        title = "Compose Multiplatform",
        summary = "Common screens with ViewModels and navigation, the same on iOS and desktop.",
        look = "Count, open Alice and come back: the count stays. Open Alice again: her screen has a new " +
            "ViewModel with a new number.",
        activity = CmpActivity::class.java,
        code = listOf(
            "kmp-shared/CmpApp.kt",
            "kmp-shared/CmpProfileScreen.kt",
            "kmp-shared/CmpProfileViewModel.kt",
            "cmp-details/CmpUserScreen.kt",
            "app/CmpActivity.kt"
        ),
        requests = listOf(
            "screen CmpProfile ",
            "screen CmpUser ",
            "CmpProfileScreen.",
            "CmpProfileViewModel.",
            "CmpUserScreen.",
            "CmpUserViewModel.",
            "fun screens"
        )
    )
)
