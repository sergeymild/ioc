from bench.frameworks.dagger import KSP
from bench.model import BASE_URL
from bench.render import Annotated, ExplicitFactories, block, call, join, key_name, lower, prefix

KOTLIN_INJECT = "0.9.0"
ANVIL = "0.1.7"
ANVIL_GROUP = "software.amazon.lastmile.kotlin.inject.anvil"


class KotlinInject(ExplicitFactories, Annotated):
    name = "kotlin-inject"
    classpath = [f"com.google.devtools.ksp:symbol-processing-gradle-plugin:{KSP}"]
    qualifier_annotation = [
        "@Qualifier",
        "@Target(",
        "    AnnotationTarget.CLASS,",
        "    AnnotationTarget.FUNCTION,",
        "    AnnotationTarget.PROPERTY_GETTER,",
        "    AnnotationTarget.VALUE_PARAMETER,",
        "    AnnotationTarget.TYPE",
        ")",
    ]
    imports = {
        "viewModel": "androidx.lifecycle.viewmodel.compose.viewModel",
        "createSavedStateHandle": "androidx.lifecycle.createSavedStateHandle",
        "Assisted": "me.tatarka.inject.annotations.Assisted",
        "Component": "me.tatarka.inject.annotations.Component",
        "Inject": "me.tatarka.inject.annotations.Inject",
        "Provides": "me.tatarka.inject.annotations.Provides",
        "Qualifier": "me.tatarka.inject.annotations.Qualifier",
        "AppScope": f"{ANVIL_GROUP}.AppScope",
        "ContributesBinding": f"{ANVIL_GROUP}.ContributesBinding",
        "ContributesTo": f"{ANVIL_GROUP}.ContributesTo",
        "MergeComponent": f"{ANVIL_GROUP}.MergeComponent",
        "SingleIn": f"{ANVIL_GROUP}.SingleIn",
        "AppComponent": "bench.app.AppComponent",
        "Factories": "bench.app.Factories",
        "TestComponent": "bench.app.TestComponent",
        "create": "bench.app.create",
    }

    def annotations(self, cls):
        if cls.kind != "plain":
            return ["@Inject"]
        result = ["@Inject"]
        if cls.singleton:
            result.append("@SingleIn(AppScope::class)")
        if cls.interface:
            result.append("@ContributesBinding(AppScope::class)")
        if cls.qualifier:
            result.append(f"@{cls.qualifier}")
        return result

    def assisted(self, cls):
        return "@Assisted "

    def factory_reference(self, screen):
        return f"component.{lower(screen.model)}"

    def app_fields(self):
        return ["lateinit var component: Factories"]

    def app_start(self):
        return ["component = AppComponent::class.create(this)"]

    def activity_content(self, lines):
        return ["val component = (application as App).component"] + lines

    def provider(self, provider):
        result = ["@Provides"]
        if provider.singleton:
            result.append("@SingleIn(AppScope::class)")
        if provider.qualifier:
            result.append(f"@{provider.qualifier}")
        parameters = [f"{key_name(dep)}: {self.qualifier(dep)}{dep.type}" for dep in provider.deps]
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
        factories = [
            f"val {lower(screen.model)}: {self.factory_type(screen)}"
            for screen in self.project.screens
        ]
        self.source(files, app, "Factories", ["interface Factories {"] + block(factories) + ["}"])
        self.source(files, app, "AppComponent", [
            "@MergeComponent(AppScope::class)",
            "@SingleIn(AppScope::class)",
            "abstract class AppComponent(@get:Provides val context: Context) : Factories",
        ])

    def injects(self, module):
        return bool(self.project.classes_of(module.path) or self.project.providers_of(module.path))

    def plugins(self, module):
        return super().plugins(module) + (["com.google.devtools.ksp"] if self.injects(module) else [])

    def dependencies(self, module):
        if module.path == ":base":
            return [f'implementation("me.tatarka.inject:kotlin-inject-runtime:{KOTLIN_INJECT}")']
        if not self.injects(module):
            return []
        compilers = [
            f"me.tatarka.inject:kotlin-inject-compiler-ksp:{KOTLIN_INJECT}",
            f"{ANVIL_GROUP}:compiler:{ANVIL}",
        ]
        result = [
            f'implementation("me.tatarka.inject:kotlin-inject-runtime:{KOTLIN_INJECT}")',
            f'implementation("{ANVIL_GROUP}:runtime:{ANVIL}")',
            f'implementation("{ANVIL_GROUP}:runtime-optional:{ANVIL}")',
        ]
        result += [f'ksp("{compiler}")' for compiler in compilers]
        if module.kind == "app" and self.project.fake:
            result += [f'kspTest("{compiler}")' for compiler in compilers]
        return result

    def fake_setup(self):
        return [
            "val application = RuntimeEnvironment.getApplication() as App",
            "application.component = TestComponent::class.create(application)",
        ]

    def fake_files(self, files):
        super().fake_files(files)
        name = self.project.fake
        real = next(cls for cls in self.project.classes.values() if cls.interface == name)
        provides = ["@Provides"] + (["@SingleIn(AppScope::class)"] if real.singleton else [])
        provides += [f"fun fake(): {name} {{", f"    return Fake{name}()", "}"]
        lines = [
            f"@MergeComponent(AppScope::class, exclude = [{real.name}::class])",
            "@SingleIn(AppScope::class)",
            "abstract class TestComponent(@get:Provides val context: Context) : Factories {",
        ] + block(provides) + ["}"]
        self.source(files, self.project.modules[":app"], "TestComponent", lines, "test")
