from bench.model import BASE_URL
from bench.render import Annotated, ExplicitFactories, block, call, join, key_name, listed_modules, lower, prefix

DAGGER = "2.61"
KSP = "2.3.16"


class Dagger(ExplicitFactories, Annotated):
    name = "dagger"
    qualifier_annotation = ["@Qualifier"]
    classpath = [f"com.google.devtools.ksp:symbol-processing-gradle-plugin:{KSP}"]
    imports = {
        "viewModel": "androidx.lifecycle.viewmodel.compose.viewModel",
        "createSavedStateHandle": "androidx.lifecycle.createSavedStateHandle",
        "Assisted": "dagger.assisted.Assisted",
        "AssistedFactory": "dagger.assisted.AssistedFactory",
        "AssistedInject": "dagger.assisted.AssistedInject",
        "Binds": "dagger.Binds",
        "BindsInstance": "dagger.BindsInstance",
        "Component": "dagger.Component",
        "Module": "dagger.Module",
        "Provides": "dagger.Provides",
        "Inject": "javax.inject.Inject",
        "Qualifier": "javax.inject.Qualifier",
        "Singleton": "javax.inject.Singleton",
        "AppComponent": "bench.app.AppComponent",
        "DaggerAppComponent": "bench.app.DaggerAppComponent",
        "TestComponent": "bench.app.TestComponent",
        "DaggerTestComponent": "bench.app.DaggerTestComponent",
    }

    def annotations(self, cls):
        return ["@Singleton"] if cls.singleton else []

    def constructor(self, cls):
        return "@Inject constructor" if cls.kind == "plain" else "@AssistedInject constructor"

    def assisted(self, cls):
        return "@Assisted "

    def nested(self, cls):
        if cls.kind == "plain":
            return []
        parameter = "id: Long" if cls.kind == "detail" else "state: SavedStateHandle"
        return [
            "@AssistedFactory",
            "interface Factory {",
            f"    fun create(@Assisted {parameter}): {cls.name}",
            "}",
        ]

    def factory_type(self, screen):
        return f"{screen.model}.Factory"

    def factory_call(self, argument):
        return f"factory.create({argument})"

    def factory_reference(self, screen):
        return f"component.{lower(screen.model)}()"

    def app_fields(self):
        return ["lateinit var component: AppComponent"]

    def app_start(self):
        return ["component = DaggerAppComponent.factory().create(this)"]

    def activity_content(self, lines):
        return ["val component = (application as App).component"] + lines

    def faked(self):
        return next((cls for cls in self.project.classes.values() if cls.interface == self.project.fake), None)

    def own_module(self, module):
        cls = self.faked() if self.project.fake else None
        return cls if cls and cls.module == module.path else None

    def bound(self, module):
        own = self.own_module(module)
        return [cls for cls in self.project.classes_of(module.path) if cls.interface and cls is not own]

    def binding(self, cls):
        result = ["@Binds"]
        if cls.qualifier:
            result.append(f"@{cls.qualifier}")
        name = lower(cls.name)
        return result + [f"fun {name}(implementation: {cls.name}): {cls.interface}"]

    def context_parameter(self):
        return "context: Context"

    def provider(self, provider):
        result = ["@Provides"]
        if provider.singleton:
            result.append("@Singleton")
        if provider.qualifier:
            result.append(f"@{provider.qualifier}")
        parameters = []
        for dep in provider.deps:
            if dep.type == "Context":
                parameters.append(self.context_parameter())
            else:
                parameters.append(f"{self.qualifier(dep)}{key_name(dep)}: {dep.type}")
        head = call(f"fun {provider.name}", parameters, f": {provider.type} {{")
        if provider.type == "String":
            return result + head + [f'    return "{BASE_URL}"', "}"]
        value = call(provider.type, [key_name(dep) for dep in provider.deps])
        return result + head + [f"    return {value[0]}"] + block(value[1:]) + ["}"]

    def module_annotations(self):
        return ["@Module"]

    def module_names(self, module):
        result = []
        if self.bound(module):
            result.append(f"{prefix(module)}BindsModule")
        if self.project.providers_of(module.path):
            result.append(f"{prefix(module)}ProvidesModule")
        if self.own_module(module):
            result.append(f"{self.project.fake}Module")
        return result

    def members(self, groups):
        return block(join(groups))

    def module_files(self, module):
        result = []
        bound = self.bound(module)
        if bound:
            name = f"{prefix(module)}BindsModule"
            lines = self.module_annotations() + [f"interface {name} {{"]
            result.append((name, lines + self.members([self.binding(cls) for cls in bound]) + ["}"]))
        providers = self.project.providers_of(module.path)
        if providers:
            name = f"{prefix(module)}ProvidesModule"
            lines = self.module_annotations() + [f"object {name} {{"]
            groups = [self.provider(provider) for provider in providers]
            result.append((name, lines + self.members(groups) + ["}"]))
        own = self.own_module(module)
        if own:
            name = f"{self.project.fake}Module"
            lines = self.module_annotations() + [f"interface {name} {{"]
            result.append((name, lines + self.members([self.binding(own)]) + ["}"]))
        return result

    def all_modules(self):
        result = []
        for module in self.project.modules.values():
            for name in self.module_names(module):
                self.registry[name] = f"{module.package}.{name}"
                result.append(name)
        return result

    def component(self, name, modules, parent=""):
        annotation = listed_modules("@Component", modules, self.width)
        factories = []
        if not parent:
            factories = [
                f"fun {lower(screen.model)}(): {screen.model}.Factory"
                for screen in self.project.screens
            ]
        factory = [
            "@Component.Factory",
            "interface Factory {",
            f"    fun create(@BindsInstance context: Context): {name}",
            "}",
        ]
        head = f"interface {name}{parent} {{"
        return ["@Singleton"] + annotation + [head] + block(join([factories, factory])) + ["}"]

    def app_files(self, files):
        super().app_files(files)
        app = self.project.modules[":app"]
        self.source(files, app, "AppComponent", self.component("AppComponent", self.all_modules()))

    def files(self):
        self.all_modules()
        return super().files()

    def injects(self, module):
        return bool(self.project.classes_of(module.path) or self.project.providers_of(module.path))

    def plugins(self, module):
        return super().plugins(module) + (["com.google.devtools.ksp"] if self.injects(module) else [])

    def dependencies(self, module):
        if module.path == ":base":
            return ['implementation("javax.inject:javax.inject:1")']
        if not self.injects(module):
            return []
        result = [
            f'implementation("com.google.dagger:dagger:{DAGGER}")',
            f'ksp("com.google.dagger:dagger-compiler:{DAGGER}")',
        ]
        if module.kind == "app" and self.project.fake:
            result.append(f'kspTest("com.google.dagger:dagger-compiler:{DAGGER}")')
        return result

    def fake_setup(self):
        return [
            "val application = RuntimeEnvironment.getApplication() as App",
            "application.component = DaggerTestComponent.factory().create(application)",
        ]

    def fake_module_annotations(self):
        return ["@Module"]

    def fake_files(self, files):
        super().fake_files(files)
        name = self.project.fake
        module_name = f"Fake{name}Module"
        provides = ["@Provides"] + (["@Singleton"] if self.faked().singleton else [])
        provides += [f"fun fake(): {name} {{", f"    return Fake{name}()", "}"]
        app = self.project.modules[":app"]
        self.registry[module_name] = f"{app.package}.{module_name}"
        lines = self.fake_module_annotations() + [f"object {module_name} {{"] + block(provides) + ["}"]
        self.source(files, app, module_name, lines, "test")
        self.test_component(files, module_name)

    def test_component(self, files, fake_module):
        replaced = f"{self.project.fake}Module"
        modules = [fake_module if module == replaced else module for module in self.all_modules()]
        lines = self.component("TestComponent", modules, " : AppComponent")
        self.source(files, self.project.modules[":app"], "TestComponent", lines, "test")

    def build_file(self, module):
        result = super().build_file(module)
        if module.kind != "app" or self.name != "dagger":
            return result
        return result + '\nksp {\n    arg("dagger.fastInit", "enabled")\n}\n'
