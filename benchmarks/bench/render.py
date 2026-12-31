import re
from pathlib import Path

from bench import testing
from bench.model import expected_graph

ROOT = Path(__file__).resolve().parent.parent
REPOSITORY = ROOT.parent

AGP = "9.5.3"
KOTLIN = "2.5.0"
COMPOSE_BOM = "2026.12.00"
ACTIVITY = "1.13.1"
LIFECYCLE = "2.11.1"
JUNIT = "4.13.2"
ROBOLECTRIC = "4.18.1"
WIDTH = 120

IMPORTS = {
    "Activity": "android.app.Activity",
    "Application": "android.app.Application",
    "Bundle": "android.os.Bundle",
    "Context": "android.content.Context",
    "Log": "android.util.Log",
    "Trace": "android.os.Trace",
    "ComponentActivity": "androidx.activity.ComponentActivity",
    "setContent": "androidx.activity.compose.setContent",
    "Composable": "androidx.compose.runtime.Composable",
    "Text": "androidx.compose.material3.Text",
    "SavedStateHandle": "androidx.lifecycle.SavedStateHandle",
    "ViewModel": "androidx.lifecycle.ViewModel",
    "Node": "bench.base.Node",
    "Marks": "bench.ui.Marks",
    "AppPreferences": "bench.ui.AppPreferences",
}


TOKEN = re.compile(r"(?<![.\w])(?<!fun )([A-Za-z_]\w*)\b(?=([(<]| \{)?)")


def application_id(variant):
    return "bench." + variant.replace("-", "")


def lower(name):
    return name[0].lower() + name[1:]


def key_name(dep):
    return lower((dep.qualifier or "") + dep.type)


def directory(module):
    return module.path[1:].replace(":", "/")


def block(lines, spaces=4):
    return [" " * spaces + line if line else line for line in lines]


def join(groups):
    result = []
    for group in groups:
        if not group:
            continue
        if result:
            result.append("")
        result += group
    return result


def call(head, arguments, tail=""):
    if not arguments:
        return [f"{head}(){tail}"]
    lines = [f"{head}("]
    lines += [f"    {argument}," for argument in arguments[:-1]]
    lines.append(f"    {arguments[-1]}")
    lines.append(f"){tail}")
    return lines


def collapse(lines, width):
    result = list(lines)
    for start in range(len(result) - 1, -1, -1):
        line = result[start]
        if not line.endswith("("):
            continue
        closing = " " * (len(line) - len(line.lstrip())) + ")"
        end = next((index for index in range(start + 1, len(result)) if result[index].startswith(closing)), None)
        if end is None:
            continue
        inner = result[start + 1:end]
        if any(part.endswith(("(", "[", "{")) or part.lstrip().startswith((")", "]", "}")) for part in inner):
            continue
        joined = line + " ".join(part.strip() for part in inner) + result[end].strip()
        if len(joined) <= width:
            result[start:end + 1] = [joined]
    return result


def listed_modules(annotation, names, width):
    items = [f"{name}::class" for name in names]
    line = f"{annotation}(modules = [{', '.join(items)}])"
    if len(line) <= width:
        return [line]
    return [f"{annotation}(", "    modules = ["] + [f"        {item}," for item in items] + ["    ]", ")"]


def node_body(salt=1):
    return [
        "override val dependencies: List<Any>",
        "    get() {",
        "        return listOf(DEPENDENCIES)",
        "    }",
        "",
        "override fun cost(): Int {",
        "    return dependencies.size + salt()",
        "}",
        "",
        "private fun salt(): Int {",
        f"    return {salt}",
        "}",
    ]


def node_members(names):
    return [line.replace("DEPENDENCIES", ", ".join(names)) for line in node_body()]


class Framework:
    name = "bare"
    classpath = []
    imports = {}

    def __init__(self, project, width=WIDTH):
        self.project = project
        self.width = width
        self.values = set()
        self.registry = dict(IMPORTS)
        self.registry.update(testing.IMPORTS)
        self.registry.update(self.imports)
        for name, module in project.interfaces.items():
            self.registry[name] = f"{project.modules[module].package}.{name}"
        for cls in project.classes.values():
            self.registry[cls.name] = f"{project.modules[cls.module].package}.{cls.name}"
        for name, module in project.external.items():
            self.registry[name] = f"{project.modules[module].package}.{name}"
        for name in project.qualifiers:
            self.registry[name] = f"bench.base.{name}"
        for screen in project.screens:
            self.registry[screen.name] = f"{project.modules[screen.module].package}.{screen.name}"

    def extra_imports(self, body):
        return []

    def kotlin(self, package, lines):
        body = "\n".join(collapse(lines, self.width)) + "\n"
        found = set(self.extra_imports(body))
        for name, called in TOKEN.findall(body):
            path = self.registry.get(name)
            if path and path.rsplit(".", 1)[0] != package and (name[0].isupper() or called or name in self.values):
                found.add(f"import {path}")
        header = [f"package {package}"]
        if found:
            header += [""] + sorted(found)
        return "\n".join(header) + "\n\n" + body

    def source(self, files, module, name, lines, sources="main", package=None):
        package = package or module.package
        path = f"{directory(module)}/src/{sources}/kotlin/{package.replace('.', '/')}/{name}.kt"
        files[path] = self.kotlin(package, lines)

    def files(self):
        files = {}
        for module in self.project.modules.values():
            for name in self.project.interfaces_of(module.path):
                self.source(files, module, name, [f"interface {name} : Node"])
            for cls in self.project.classes_of(module.path):
                self.source(files, module, cls.name, self.class_lines(cls))
            for screen in self.project.screens:
                if screen.module == module.path:
                    self.source(files, module, screen.name, self.screen_lines(screen))
            for name, lines in self.module_files(module):
                self.source(files, module, name, lines)
            files[f"{directory(module)}/build.gradle.kts"] = self.build_file(module)
        self.shared_files(files)
        self.app_files(files)
        self.gradle_files(files)
        self.test_files(files)
        return files

    def annotations(self, cls):
        return []

    def constructor(self, cls):
        return ""

    def qualifier(self, dep):
        return ""

    def assisted(self, cls):
        return ""

    def nested(self, cls):
        return []

    def parameters(self, cls):
        result = []
        if cls.kind == "detail":
            result.append(f"{self.assisted(cls)}private val id: Long")
        if cls.kind == "viewmodel":
            result.append(f"{self.assisted(cls)}state: SavedStateHandle")
        for dep in cls.deps:
            result.append(f"{self.qualifier(dep)}private val {key_name(dep)}: {dep.type}")
        return result

    def class_lines(self, cls):
        parents = "Node"
        if cls.interface:
            parents = cls.interface
        if cls.kind != "plain":
            parents = "ViewModel(), Node"
        parameters = self.parameters(cls)
        constructor = self.constructor(cls)
        head = f"class {cls.name}" + (f" {constructor}" if constructor else "")
        if parameters or constructor:
            declaration = call(head, parameters, f" : {parents} {{")
        else:
            declaration = [f"{head} : {parents} {{"]
        names = ["id"] if cls.kind == "detail" else []
        names += [key_name(dep) for dep in cls.deps]
        title = ['val title: String? = state["title"]'] if cls.kind == "viewmodel" else []
        body = join([self.nested(cls), title, node_members(names)])
        return self.annotations(cls) + declaration + block(body) + ["}"]

    def screen_parameters(self, screen):
        return []

    def screen_model(self, screen):
        return []

    def screen_lines(self, screen):
        parameters = ["id: Long"] if screen.value is not None else []
        parameters += self.screen_parameters(screen)
        body = ['val start = Marks.begin("di:viewModel")']
        body += self.screen_model(screen)
        body += [
            "Marks.viewModel(start, model)",
            'Text("${model.cost()}")',
        ]
        head = f"fun {screen.name}({', '.join(parameters)}) {{"
        return ["@Composable", head] + block(body) + ["}"]

    def module_files(self, module):
        return []

    def shared_files(self, files):
        base = self.project.modules[":base"]
        self.source(files, base, "Node", [
            "interface Node {",
            "    val dependencies: List<Any>",
            "",
            "    fun cost(): Int",
            "}",
        ])
        thirdparty = self.project.modules[":thirdparty"]
        for name, owner in self.project.external.items():
            if owner != ":thirdparty":
                continue
            head = [f"class {name}(private val baseUrl: String) : Node {{"]
            self.source(files, thirdparty, name, head + block(node_members(["baseUrl"])) + ["}"])
        ui = self.project.modules[":ui"]
        head = ["class AppPreferences(private val context: Context) : Node {"]
        self.source(files, ui, "AppPreferences", head + block(node_members(["context"])) + ["}"])
        self.source(files, ui, "Marks", [
            "object Marks {",
            "    var model: Node? = null",
            "    private var activityStart = 0L",
            "    private var createdAt = 0L",
            "    private val logged = mutableSetOf<String>()",
            "",
            "    fun begin(section: String): Long {",
            "        Trace.beginSection(section)",
            "        return System.nanoTime()",
            "    }",
            "",
            "    fun activity() {",
            "        activityStart = System.nanoTime()",
            "    }",
            "",
            "    fun created() {",
            "        createdAt = System.nanoTime()",
            '        log("activity", createdAt - activityStart)',
            "    }",
            "",
            "    fun factory(vararg read: Any) {",
            '        log("factory", System.nanoTime() - createdAt)',
            "    }",
            "",
            "    fun graph(start: Long) {",
            '        end("graph", start)',
            "    }",
            "",
            "    fun viewModel(start: Long, created: Node) {",
            "        model = created",
            '        end("viewModel", start)',
            '        log("screen", System.nanoTime() - activityStart)',
            "    }",
            "",
            "    private fun end(name: String, start: Long) {",
            "        val time = System.nanoTime() - start",
            "        Trace.endSection()",
            "        log(name, time)",
            "    }",
            "",
            "    private fun log(name: String, time: Long) {",
            "        if (logged.add(name)) {",
            '            Log.i("DiBench", "$name=${time / 1000}")',
            "        }",
            "    }",
            "}",
        ])

    def app_annotations(self):
        return []

    def app_fields(self):
        return []

    def app_start(self):
        return []

    def activity_annotations(self):
        return []

    def activity_call(self, screen):
        value = f"{screen.value}L" if screen.value is not None else ""
        return f"{screen.name}({value})"

    def activity_content(self, lines):
        return lines

    def factory_lines(self):
        return []

    def app_files(self, files):
        app = self.project.modules[":app"]
        start = ['val start = Marks.begin("di:graph")', "super.onCreate()"] + self.app_start() + ["Marks.graph(start)"]
        on_create = ["override fun onCreate() {"] + block(start) + ["}"]
        lines = self.app_annotations() + ["class App : Application() {"]
        lines += block(join([self.app_fields(), on_create])) + ["}"]
        self.source(files, app, "App", lines)
        branches = [f"{index} -> {self.activity_call(screen)}" for index, screen in enumerate(self.project.screens)]
        when = ["when (screen) {"] + block(branches) + ["}"]
        content = ["setContent {"] + block(self.activity_content(when)) + ["}"]
        body = [
            "override fun onCreate(savedInstanceState: Bundle?) {",
            "    Marks.activity()",
            "    super.onCreate(savedInstanceState)",
            "    Marks.created()",
        ] + block(self.factory_lines()) + [
            "    Marks.factory(defaultViewModelProviderFactory)",
            '    val screen = intent.getIntExtra("screen", 0)',
        ] + block(content) + ["}"]
        lines = self.activity_annotations() + ["class MainActivity : ComponentActivity() {"]
        lines += block(body) + ["}"]
        self.source(files, app, "MainActivity", lines)
        files["app/src/main/AndroidManifest.xml"] = "\n".join([
            '<manifest xmlns:android="http://schemas.android.com/apk/res/android">',
            '    <application android:name=".App" android:label="bench">',
            '        <activity android:name=".MainActivity" android:exported="true">',
            "            <intent-filter>",
            '                <action android:name="android.intent.action.MAIN" />',
            '                <category android:name="android.intent.category.LAUNCHER" />',
            "            </intent-filter>",
            "        </activity>",
            "    </application>",
            "</manifest>",
        ]) + "\n"

    def plugins(self, module):
        result = {
            "jvm": ["org.jetbrains.kotlin.jvm"],
            "android": ["com.android.library"],
            "feature": ["com.android.library", "org.jetbrains.kotlin.plugin.compose"],
            "app": ["com.android.application", "org.jetbrains.kotlin.plugin.compose"],
        }
        return list(result[module.kind])

    def dependencies(self, module):
        return []

    def library_dependencies(self, module):
        result = []
        if module.kind in ("feature", "app"):
            result += [
                f'implementation(platform("androidx.compose:compose-bom:{COMPOSE_BOM}"))',
                'implementation("androidx.compose.material3:material3")',
                f'implementation("androidx.activity:activity-compose:{ACTIVITY}")',
                f'implementation("androidx.lifecycle:lifecycle-viewmodel-compose:{LIFECYCLE}")',
                f'implementation("androidx.lifecycle:lifecycle-viewmodel-savedstate:{LIFECYCLE}")',
            ]
        if module.kind == "app":
            result += [
                f'testImplementation("junit:junit:{JUNIT}")',
                f'testImplementation("org.robolectric:robolectric:{ROBOLECTRIC}")',
            ]
        return result

    def build_file(self, module):
        plugins = ["plugins {"] + [f'    id("{name}")' for name in self.plugins(module)] + ["}"]
        if module.kind == "jvm":
            setup = ["kotlin {", "    jvmToolchain(21)", "}"]
        else:
            setup = ["android {", f'    namespace = "{module.package}"']
            setup += block([
                "compileSdk {",
                "    version = release(37) {",
                "        minorApiLevel = 1",
                "    }",
                "}",
                "",
                "defaultConfig {",
                "    minSdk = 24",
            ])
            if module.kind == "app":
                setup.append("        targetSdk = 37")
                setup.append(f'        applicationId = "{application_id(self.name)}"')
            setup += block([
                "}",
                "",
                "compileOptions {",
                "    sourceCompatibility = JavaVersion.VERSION_21",
                "    targetCompatibility = JavaVersion.VERSION_21",
                "}",
            ])
            if module.kind == "app":
                setup += block([
                    "",
                    "testOptions {",
                    "    unitTests.isIncludeAndroidResources = true",
                    "    unitTests.all { it.forkEvery = 1 }",
                    "}",
                    "",
                    "buildTypes {",
                    "    release {",
                    "        isMinifyEnabled = true",
                    '        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))',
                    '        signingConfig = signingConfigs.getByName("debug")',
                    "    }",
                    "}",
                ])
            setup.append("}")
        configuration = "api" if module.path.endswith(":api") else "implementation"
        projects = [f'{configuration}(project("{path}"))' for path in sorted(module.deps)]
        dependencies = projects + self.library_dependencies(module) + self.dependencies(module)
        lines = join([plugins, setup, ["dependencies {"] + block(dependencies) + ["}"]])
        return "\n".join(lines) + "\n"

    def settings_includes(self):
        return []

    def root_plugins(self):
        return []

    def gradle_files(self, files):
        includes = [f'    includeBuild("{path}")' for path in self.settings_includes()]
        settings = ["pluginManagement {"] + includes + [
            "    repositories {",
            "        google()",
            "        mavenCentral()",
            "        gradlePluginPortal()",
            "    }",
            "}",
            "",
            "dependencyResolutionManagement {",
            "    repositories {",
            "        google()",
            "        mavenCentral()",
            "    }",
            "}",
            "",
            f'rootProject.name = "bench-{self.name}"',
            "",
        ]
        settings += [f'includeBuild("{path}")' for path in self.settings_includes()]
        settings += [f'include("{path}")' for path in sorted(self.project.modules)]
        files["settings.gradle.kts"] = "\n".join(settings) + "\n"
        classpath = [
            f"com.android.tools.build:gradle:{AGP}",
            f"org.jetbrains.kotlin:kotlin-gradle-plugin:{KOTLIN}",
            f"org.jetbrains.kotlin:compose-compiler-gradle-plugin:{KOTLIN}",
        ] + self.classpath
        root = ["buildscript {", "    repositories {", "        google()", "        mavenCentral()", "    }"]
        root += ["    dependencies {"] + [f'        classpath("{name}")' for name in classpath] + ["    }", "}"]
        root = join([root, self.root_plugins()])
        files["build.gradle.kts"] = "\n".join(root) + "\n"
        files["gradle.properties"] = "\n".join([
            "org.gradle.jvmargs=-Xmx3g -XX:MaxMetaspaceSize=4g",
            "kotlin.daemon.jvmargs=-Xmx3g",
            "org.gradle.parallel=true",
            "org.gradle.configuration-cache=true",
            "org.gradle.caching=false",
            "org.gradle.daemon.idletimeout=600000",
            "android.useAndroidX=true",
        ]) + "\n"

    def test_files(self, files):
        app = self.project.modules[":app"]
        self.source(files, app, "GraphTest", self.graph_test(), "test")
        self.source(files, app, "Support", testing.SUPPORT, "test")
        if self.project.fake:
            self.fake_files(files)
        elif self.project.broken:
            files["app/src/test/resources/graph.txt"] = "mistake was not detected\n"
        else:
            files["app/src/test/resources/graph.txt"] = expected_graph(self.project)
        files["app/src/test/resources/robolectric.properties"] = "sdk=36\n"

    def graph_test(self):
        screens = len(self.project.screens)
        return [
            "@RunWith(RobolectricTestRunner::class)",
            "class GraphTest {",
            "    @Test",
            "    fun `builds the same graph`() {",
            f"        val models = (0 until {screens}).map {{ open(it) }}",
            '        val expected = javaClass.getResource("/graph.txt")!!.readText()',
            "        assertEquals(expected, describe(models))",
            "    }",
            "}",
        ]

    def fake_class(self):
        name = self.project.fake
        head = [f"class Fake{name} : {name} {{"]
        return head + block(node_members([])) + ["}"]

    def fake_setup(self):
        return []

    def fake_test(self, annotations, setup):
        name = self.project.fake
        body = setup + [
            "val model = open(0)",
            f'assertTrue(describe(listOf(model)).contains("Fake{name}"))',
        ]
        return annotations + [
            "class FakeTest {",
            "    @Test",
            "    fun `gets the fake`() {",
        ] + block(body, 8) + ["    }", "}"]

    def fake_files(self, files):
        app = self.project.modules[":app"]
        self.source(files, app, f"Fake{self.project.fake}", self.fake_class(), "test")
        lines = self.fake_test(["@RunWith(RobolectricTestRunner::class)"], self.fake_setup())
        self.source(files, app, "FakeTest", lines, "test")


def prefix(module):
    name = module.path.split(":")[-1]
    if name == "impl":
        name = module.path.split(":")[-2]
    return name[0].upper() + name[1:]


class Annotated(Framework):
    qualifier_annotation = []

    def shared_files(self, files):
        super().shared_files(files)
        base = self.project.modules[":base"]
        for name in self.project.qualifiers:
            self.source(files, base, name, self.qualifier_annotation + [f"annotation class {name}"])

    def qualifier(self, dep):
        return f"@{dep.qualifier} " if dep.qualifier else ""


class ExplicitFactories:
    def factory_type(self, screen):
        argument = "Long" if screen.value is not None else "SavedStateHandle"
        return f"({argument}) -> {screen.model}"

    def factory_call(self, argument):
        return f"factory({argument})"

    def screen_parameters(self, screen):
        return [f"factory: {self.factory_type(screen)}"]

    def screen_model(self, screen):
        argument = "id" if screen.value is not None else "createSavedStateHandle()"
        return [f"val model = viewModel {{ {self.factory_call(argument)} }}"]

    def factory_reference(self, screen):
        return lower(screen.model)

    def activity_call(self, screen):
        arguments = [f"{screen.value}L"] if screen.value is not None else []
        arguments.append(self.factory_reference(screen))
        return f"{screen.name}({', '.join(arguments)})"
