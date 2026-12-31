from bench.frameworks.dagger import DAGGER, Dagger
from bench.render import KOTLIN, Annotated, block

HILT_COMPOSE = "1.4.0"


class Hilt(Dagger):
    name = "hilt"
    classpath = Dagger.classpath + [f"com.google.dagger:hilt-android-gradle-plugin:{DAGGER}"]
    imports = dict(Dagger.imports, **{
        "AndroidEntryPoint": "dagger.hilt.android.AndroidEntryPoint",
        "ApplicationContext": "dagger.hilt.android.qualifiers.ApplicationContext",
        "HiltAndroidApp": "dagger.hilt.android.HiltAndroidApp",
        "HiltAndroidRule": "dagger.hilt.android.testing.HiltAndroidRule",
        "HiltAndroidTest": "dagger.hilt.android.testing.HiltAndroidTest",
        "HiltTestApplication": "dagger.hilt.android.testing.HiltTestApplication",
        "HiltViewModel": "dagger.hilt.android.lifecycle.HiltViewModel",
        "InstallIn": "dagger.hilt.InstallIn",
        "SingletonComponent": "dagger.hilt.components.SingletonComponent",
        "TestInstallIn": "dagger.hilt.testing.TestInstallIn",
        "Rule": "org.junit.Rule",
        "hiltViewModel": "androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel",
    })

    def root_plugins(self):
        return [
            "subprojects {",
            "    configurations.configureEach {",
            f'        resolutionStrategy.force("org.jetbrains.kotlin:kotlin-metadata-jvm:{KOTLIN}")',
            "    }",
            "}",
        ]

    def annotations(self, cls):
        if cls.kind == "viewmodel":
            return ["@HiltViewModel"]
        if cls.kind == "detail":
            return [f"@HiltViewModel(assistedFactory = {cls.name}.Factory::class)"]
        return super().annotations(cls)

    def constructor(self, cls):
        return "@AssistedInject constructor" if cls.kind == "detail" else "@Inject constructor"

    def assisted(self, cls):
        return "@Assisted " if cls.kind == "detail" else ""

    def nested(self, cls):
        return super().nested(cls) if cls.kind == "detail" else []

    def screen_parameters(self, screen):
        return []

    def screen_model(self, screen):
        if screen.value is None:
            return [f"val model: {screen.model} = hiltViewModel()"]
        head = f"val model = hiltViewModel<{screen.model}, {screen.model}.Factory> {{"
        return [head, "    it.create(id)", "}"]

    def activity_call(self, screen):
        value = f"{screen.value}L" if screen.value is not None else ""
        return f"{screen.name}({value})"

    def app_annotations(self):
        return ["@HiltAndroidApp"]

    def app_fields(self):
        return []

    def app_start(self):
        return []

    def activity_annotations(self):
        return ["@AndroidEntryPoint"]

    def activity_content(self, lines):
        return lines

    def context_parameter(self):
        return "@ApplicationContext context: Context"

    def module_annotations(self):
        return ["@Module", "@InstallIn(SingletonComponent::class)"]

    def app_files(self, files):
        Annotated.app_files(self, files)

    def plugins(self, module):
        result = super().plugins(module)
        if self.injects(module) and module.kind != "jvm":
            result.append("com.google.dagger.hilt.android")
        return result

    def dependencies(self, module):
        if module.path == ":base":
            return ['implementation("javax.inject:javax.inject:1")']
        if not self.injects(module):
            return []
        runtime = "hilt-core" if module.kind == "jvm" else "hilt-android"
        result = [
            f'implementation("com.google.dagger:{runtime}:{DAGGER}")',
            f'ksp("com.google.dagger:hilt-compiler:{DAGGER}")',
        ]
        if module.kind == "feature":
            result.append(f'implementation("androidx.hilt:hilt-lifecycle-viewmodel-compose:{HILT_COMPOSE}")')
        if module.kind == "app" and self.project.fake:
            result += [
                f'testImplementation("com.google.dagger:hilt-android-testing:{DAGGER}")',
                f'kspTest("com.google.dagger:hilt-compiler:{DAGGER}")',
            ]
        return result

    def fake_module_annotations(self):
        return [
            "@Module",
            "@TestInstallIn(",
            "    components = [SingletonComponent::class],",
            f"    replaces = [{self.project.fake}Module::class]",
            ")",
        ]

    def test_component(self, files, fake_module):
        pass

    def fake_test(self, annotations, setup):
        annotations = ["@HiltAndroidTest"] + annotations + ["@Config(application = HiltTestApplication::class)"]
        lines = super().fake_test(annotations, setup)
        start = lines.index("class FakeTest {") + 1
        rule = ["@get:Rule", "val hilt = HiltAndroidRule(this)", ""]
        return lines[:start] + block(rule) + lines[start:]

    def fake_setup(self):
        return []

