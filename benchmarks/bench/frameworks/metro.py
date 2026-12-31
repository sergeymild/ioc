from bench.model import BASE_URL
from bench.render import Annotated, block, call, join, key_name, prefix

METRO = "1.6.1"


class Metro(Annotated):
    name = "metro"
    classpath = [f"dev.zacsweers.metro:gradle-plugin:{METRO}"]
    qualifier_annotation = ["@Qualifier"]
    imports = {
        "AppScope": "dev.zacsweers.metro.AppScope",
        "Assisted": "dev.zacsweers.metro.Assisted",
        "AssistedFactory": "dev.zacsweers.metro.AssistedFactory",
        "AssistedInject": "dev.zacsweers.metro.AssistedInject",
        "ContributesBinding": "dev.zacsweers.metro.ContributesBinding",
        "ContributesIntoMap": "dev.zacsweers.metro.ContributesIntoMap",
        "ContributesTo": "dev.zacsweers.metro.ContributesTo",
        "BindingContainer": "dev.zacsweers.metro.BindingContainer",
        "DependencyGraph": "dev.zacsweers.metro.DependencyGraph",
        "Inject": "dev.zacsweers.metro.Inject",
        "Provides": "dev.zacsweers.metro.Provides",
        "Qualifier": "dev.zacsweers.metro.Qualifier",
        "SingleIn": "dev.zacsweers.metro.SingleIn",
        "createGraphFactory": "dev.zacsweers.metro.createGraphFactory",
        "createDynamicGraphFactory": "dev.zacsweers.metro.createDynamicGraphFactory",
        "KClass": "kotlin.reflect.KClass",
        "CompositionLocalProvider": "androidx.compose.runtime.CompositionLocalProvider",
        "CreationExtras": "androidx.lifecycle.viewmodel.CreationExtras",
        "LocalMetroViewModelFactory": "dev.zacsweers.metrox.viewmodel.LocalMetroViewModelFactory",
        "ManualViewModelAssistedFactory": "dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory",
        "ManualViewModelAssistedFactoryKey": "dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey",
        "MetroViewModelFactory": "dev.zacsweers.metrox.viewmodel.MetroViewModelFactory",
        "ViewModelAssistedFactory": "dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory",
        "ViewModelAssistedFactoryKey": "dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey",
        "ViewModelGraph": "dev.zacsweers.metrox.viewmodel.ViewModelGraph",
        "assistedMetroViewModel": "dev.zacsweers.metrox.viewmodel.assistedMetroViewModel",
        "AppGraph": "bench.app.AppGraph",
    }

    def annotations(self, cls):
        if cls.kind != "plain":
            return ["@AssistedInject"]
        result = ["@SingleIn(AppScope::class)"] if cls.singleton else []
        if cls.qualifier:
            result.append(f"@{cls.qualifier}")
        result.append("@ContributesBinding(AppScope::class)" if cls.interface else "@Inject")
        return result

    def assisted(self, cls):
        return "@Assisted "

    def nested(self, cls):
        if cls.kind == "plain":
            return []
        if cls.kind == "detail":
            return [
                "@AssistedFactory",
                "@ManualViewModelAssistedFactoryKey",
                "@ContributesIntoMap(AppScope::class)",
                "interface Factory : ManualViewModelAssistedFactory {",
                f"    fun create(@Assisted id: Long): {cls.name}",
                "}",
            ]
        return [
            "@AssistedFactory",
            f"@ViewModelAssistedFactoryKey({cls.name}::class)",
            "@ContributesIntoMap(AppScope::class)",
            "fun interface Factory : ViewModelAssistedFactory {",
            f"    override fun create(extras: CreationExtras): {cls.name} {{",
            "        return create(extras.createSavedStateHandle())",
            "    }",
            "",
            f"    fun create(@Assisted state: SavedStateHandle): {cls.name}",
            "}",
        ]

    def extra_imports(self, body):
        if ".createSavedStateHandle(" in body:
            return ["import androidx.lifecycle.createSavedStateHandle"]
        return []

    def screen_model(self, screen):
        if screen.value is None:
            return [f"val model: {screen.model} = assistedMetroViewModel()"]
        head = f"val model = assistedMetroViewModel<{screen.model}, {screen.model}.Factory> {{"
        return [head, "    create(id)", "}"]

    def app_fields(self):
        return ["lateinit var graph: AppGraph"]

    def app_start(self):
        return ["graph = createGraphFactory<AppGraph.Factory>().create(this)"]

    def factory_lines(self):
        return ["val factory = (application as App).graph.metroViewModelFactory"]

    def activity_content(self, lines):
        head = "CompositionLocalProvider(LocalMetroViewModelFactory provides factory) {"
        return [head] + block(lines) + ["}"]

    def provider(self, provider):
        result = ["@Provides"]
        if provider.singleton:
            result.append("@SingleIn(AppScope::class)")
        if provider.qualifier:
            result.append(f"@{provider.qualifier}")
        parameters = [f"{self.qualifier(dep)}{key_name(dep)}: {dep.type}" for dep in provider.deps]
        head = call(f"fun {provider.name}", parameters, f": {provider.type} {{")
        if provider.type == "String":
            return result + head + [f'    return "{BASE_URL}"', "}"]
        value = call(provider.type, [key_name(dep) for dep in provider.deps])
        return result + head + [f"    return {value[0]}"] + block(value[1:]) + ["}"]

    def module_files(self, module):
        providers = self.project.providers_of(module.path)
        if not providers:
            return []
        name = f"{prefix(module)}Providers"
        lines = ["@ContributesTo(AppScope::class)", f"interface {name} {{"]
        lines += block(join([self.provider(provider) for provider in providers])) + ["}"]
        return [(name, lines)]

    def app_files(self, files):
        super().app_files(files)
        app = self.project.modules[":app"]
        self.source(files, app, "AppGraph", [
            "@DependencyGraph(AppScope::class)",
            "interface AppGraph : ViewModelGraph {",
            "    @DependencyGraph.Factory",
            "    interface Factory {",
            "        fun create(@Provides context: Context): AppGraph",
            "    }",
            "}",
        ])
        self.source(files, app, "BenchViewModelFactory", [
            "@Inject",
            "@ContributesBinding(AppScope::class)",
            "@SingleIn(AppScope::class)",
            "class BenchViewModelFactory(",
            "    override val viewModelProviders: Map<KClass<out ViewModel>, () -> ViewModel>,",
            "    override val assistedFactoryProviders: Map<KClass<out ViewModel>, () -> ViewModelAssistedFactory>,",
            "    override val manualAssistedFactoryProviders: Map<KClass<out ManualViewModelAssistedFactory>, () -> ManualViewModelAssistedFactory>",
            ") : MetroViewModelFactory()",
        ])

    def injects(self, module):
        if module.path == ":base":
            return True
        return bool(self.project.classes_of(module.path) or self.project.providers_of(module.path))

    def plugins(self, module):
        return super().plugins(module) + (["dev.zacsweers.metro"] if self.injects(module) else [])

    def dependencies(self, module):
        if module.kind in ("feature", "app"):
            return [f'implementation("dev.zacsweers.metro:metrox-viewmodel-compose:{METRO}")']
        return []

    def fake_setup(self):
        return [
            "val application = RuntimeEnvironment.getApplication() as App",
            "application.graph = createDynamicGraphFactory<AppGraph.Factory>(Fakes).create(application)",
        ]

    def fake_files(self, files):
        super().fake_files(files)
        name = self.project.fake
        real = next(cls for cls in self.project.classes.values() if cls.interface == name)
        provides = ["@Provides"] + (["@SingleIn(AppScope::class)"] if real.singleton else [])
        provides += [f"fun fake(): {name} {{", f"    return Fake{name}()", "}"]
        lines = ["@BindingContainer", "object Fakes {"] + block(provides) + ["}"]
        self.source(files, self.project.modules[":app"], "Fakes", lines, "test")
