import sys

from bench.model import BASE_URL
from bench.render import ExplicitFactories, Framework, block, call, collapse, key_name, lower


class Manual(ExplicitFactories, Framework):
    name = "none"
    imports = {
        "viewModel": "androidx.lifecycle.viewmodel.compose.viewModel",
        "createSavedStateHandle": "androidx.lifecycle.createSavedStateHandle",
        "AppGraph": "bench.app.AppGraph",
    }

    def app_fields(self):
        return ["lateinit var graph: AppGraph"]

    def app_start(self):
        return ["graph = AppGraph(this)"]

    def activity_content(self, lines):
        return ["val graph = (application as App).graph"] + lines

    def factory_reference(self, screen):
        return f"graph::{lower(screen.model)}"

    def argument(self, dep):
        if dep.type == "Context":
            return "context"
        binding = self.project.binding(dep)
        if binding is None or binding.singleton:
            return key_name(dep)
        return f"{key_name(dep)}()"

    def member(self, name, type_name, singleton, value):
        if not singleton:
            return self.function(f"open fun {name}(): {type_name}", value)
        head = f"open val {name}: {type_name} by lazy"
        line = f"{head} {{ {collapse(value, sys.maxsize)[0]} }}"
        if len(line) + 4 <= self.width:
            return [line]
        return [f"{head} {{"] + block(value) + ["}"]

    def function(self, head, value):
        return [f"{head} = {value[0]}"] + value[1:]

    def provider_value(self, provider):
        if provider.type == "String":
            return [f'"{BASE_URL}"']
        return call(provider.type, [self.argument(dep) for dep in provider.deps])

    def provider_member(self, provider):
        name = key_name(provider)
        return self.member(name, provider.type, provider.singleton, self.provider_value(provider))

    def class_member(self, cls):
        type_name = cls.interface or cls.name
        name = lower((cls.qualifier or "") + type_name)
        value = call(cls.name, [self.argument(dep) for dep in cls.deps])
        return self.member(name, type_name, cls.singleton, value)

    def model_member(self, cls):
        first = "id: Long" if cls.kind == "detail" else "state: SavedStateHandle"
        arguments = ["id" if cls.kind == "detail" else "state"]
        arguments += [self.argument(dep) for dep in cls.deps]
        value = call(cls.name, arguments)
        return self.function(f"fun {lower(cls.name)}({first}): {cls.name}", value)

    def app_files(self, files):
        super().app_files(files)
        members = []
        for provider in self.project.providers:
            members.append(self.provider_member(provider))
        for cls in self.project.classes.values():
            if cls.kind == "plain":
                members.append(self.class_member(cls))
            else:
                members.append(self.model_member(cls))
        lines = ["open class AppGraph(private val context: Context) {"]
        for index, member in enumerate(members):
            lines += ([""] if index else []) + block(member)
        app = self.project.modules[":app"]
        self.source(files, app, "AppGraph", lines + ["}"])

    def fake_setup(self):
        return [
            "val application = RuntimeEnvironment.getApplication() as App",
            "application.graph = FakeGraph(application)",
        ]

    def fake_files(self, files):
        super().fake_files(files)
        name = self.project.fake
        cls = next(cls for cls in self.project.classes.values() if cls.interface == name)
        member = self.member(lower(name), name, cls.singleton, [f"Fake{name}()"])
        member[0] = member[0].replace("open ", "override ")
        lines = ["class FakeGraph(context: Context) : AppGraph(context) {"] + block(member) + ["}"]
        self.source(files, self.project.modules[":app"], "FakeGraph", lines, "test")
