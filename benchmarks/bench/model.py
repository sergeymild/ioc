import random
from dataclasses import dataclass, field
from statistics import median

SIZES = {
    "small": (2, 3, 100),
    "medium": (9, 8, 600),
    "large": (32, 32, 3000),
}
SEED = 20261227
DEPTH = 15
BASE_URL = "https://bench.example/"
PACKAGE = "bench"


@dataclass(frozen=True)
class Dep:
    type: str
    qualifier: str = None


@dataclass
class Module:
    path: str
    kind: str
    package: str
    deps: set = field(default_factory=set)


@dataclass
class Cls:
    name: str
    module: str
    kind: str = "plain"
    interface: str = None
    qualifier: str = None
    singleton: bool = False
    deps: list = field(default_factory=list)
    level: int = 0


@dataclass
class Provider:
    name: str
    type: str
    module: str
    qualifier: str = None
    singleton: bool = True
    deps: list = field(default_factory=list)


@dataclass
class Screen:
    name: str
    module: str
    model: str
    value: int = None


@dataclass
class Project:
    size: str
    depth: int = DEPTH
    modules: dict = field(default_factory=dict)
    interfaces: dict = field(default_factory=dict)
    classes: dict = field(default_factory=dict)
    providers: list = field(default_factory=list)
    external: dict = field(default_factory=dict)
    screens: list = field(default_factory=list)
    qualifiers: list = field(default_factory=list)
    fake: str = None
    broken: bool = False
    implementations: dict = field(default_factory=dict)

    def add(self, cls):
        self.classes[cls.name] = cls
        if cls.interface:
            self.implementations.setdefault((cls.interface, cls.qualifier), cls)
        return cls

    def classes_of(self, module):
        return [cls for cls in self.classes.values() if cls.module == module]

    def providers_of(self, module):
        return [provider for provider in self.providers if provider.module == module]

    def interfaces_of(self, module):
        return [name for name, owner in self.interfaces.items() if owner == module]

    def owner(self, type_name):
        if type_name in self.interfaces:
            return self.interfaces[type_name]
        if type_name in self.classes:
            return self.classes[type_name].module
        return self.external.get(type_name)

    def binding(self, dep):
        for provider in self.providers:
            if provider.type == dep.type and provider.qualifier == dep.qualifier:
                return provider
        if dep.type in self.interfaces:
            return self.implementations.get((dep.type, dep.qualifier))
        return self.classes.get(dep.type)

    def injectable(self):
        return len(self.classes)


def split(total, parts):
    return [total // parts + (1 if index < total % parts else 0) for index in range(parts)]


def generate(size, depth=DEPTH):
    areas, features, total = SIZES[size]
    rnd = random.Random(f"{SEED}-{size}")
    picks = random.Random(f"{SEED}-{size}-{depth}")
    project = Project(size, depth)
    project.qualifiers = ["BaseUrl", "Memory", "Disk"]
    add_module(project, ":base", "jvm", "base")
    add_module(project, ":thirdparty", "jvm", "thirdparty", [":base"])
    add_module(project, ":ui", "android", "ui", [":base"])
    add_module(project, ":app", "app", "app", [":base", ":ui", ":thirdparty"])
    project.external["AppPreferences"] = ":ui"
    project.providers.append(Provider("baseUrl", "String", ":app", "BaseUrl", False))
    project.providers.append(Provider("appPreferences", "AppPreferences", ":app", deps=[Dep("Context")]))

    core = round(total * 0.7 / areas)
    core_top = max(3, round(depth * 0.6))
    for area in range(areas):
        generate_area(project, rnd, picks, area, core, core_top)
    for index, count in enumerate(split(total - core * areas, features)):
        generate_feature(project, rnd, picks, index, count, areas, core_top)
    consume_rest(project, picks)
    app = project.modules[":app"]
    app.deps.update(path for path in project.modules if path != ":app")
    return project


def add_module(project, path, kind, package, deps=()):
    module = Module(path, kind, f"{PACKAGE}.{package}", set(deps))
    project.modules[path] = module
    return module


def unscoped(project, dep):
    binding = project.binding(dep)
    return binding is not None and dep.type != "String" and not binding.singleton


def level_of(project, dep):
    binding = project.binding(dep)
    return binding.level if isinstance(binding, Cls) else 1


def depend(project, cls, dep):
    cls.deps.append(dep)
    owner = project.owner(dep.type)
    if owner and owner != cls.module:
        project.modules[cls.module].deps.add(owner)


def as_dep(cls):
    return Dep(cls.interface or cls.name, cls.qualifier)


def generate_area(project, rnd, picks, area, count, top):
    api = f":core:a{area}:api"
    impl = f":core:a{area}:impl"
    add_module(project, api, "jvm", f"core.a{area}.api", [":base"])
    add_module(project, impl, "jvm", f"core.a{area}.impl", [":base", ":thirdparty", api])
    client = f"A{area}Client"
    project.external[client] = ":thirdparty"
    project.providers.append(
        Provider(f"a{area}Client", client, impl, singleton=False, deps=[Dep("String", "BaseUrl")])
    )
    services = max(2, count // 5)
    store = f"A{area}Store"
    project.interfaces[store] = api
    helpers = [
        Cls(f"A{area}Helper{index}", impl, singleton=rnd.random() < 0.4)
        for index in range(count - services - 2)
    ]
    interfaces = [
        Cls(f"A{area}{name}Store", impl, interface=store, qualifier=name, singleton=True)
        for name in ("Memory", "Disk")
    ]
    for index in range(services):
        name = f"A{area}Service{index}"
        project.interfaces[name] = api
        interfaces.append(Cls(f"{name}Impl", impl, interface=name, singleton=rnd.random() < 0.6))
    rnd.shuffle(helpers)
    rnd.shuffle(interfaces)
    leaves = max(1, count // 10)
    for index, node in enumerate(helpers):
        rest = len(helpers) - leaves
        node.level = 1 if index < leaves else 2 + (index - leaves) * (top - 2) // rest
    for index, node in enumerate(interfaces):
        node.level = top - (len(interfaces) - 1 - index) * (top - 1) // len(interfaces)
    nodes = sorted(helpers + interfaces, key=lambda node: node.level)
    for node in nodes:
        project.add(node)
    wanted = [rnd.randint(1, 3) for _ in nodes]

    lower = rnd.sample(range(area), min(3, area))
    outside = [
        cls
        for other in lower
        for cls in project.classes_of(f":core:a{other}:impl")
        if cls.interface
    ]
    first = next(node for node in nodes if node.level == 2)
    for node, amount in zip(nodes, wanted):
        if node.level == 1:
            continue
        local = [as_dep(other) for other in nodes if other.level < node.level]
        far = [as_dep(other) for other in outside if other.level < node.level]
        if node is first:
            depend(project, node, Dep(client))
        else:
            spine = [as_dep(other) for other in nodes + outside if other.level == node.level - 1]
            depend(project, node, picks.choice(spine))
        for _ in range(amount * 3):
            if len(node.deps) >= amount:
                break
            dep = picks.choice(far if far and picks.random() < 0.25 else local)
            if dep in node.deps:
                continue
            if unscoped(project, dep) and any(unscoped(project, other) for other in node.deps):
                continue
            depend(project, node, dep)

    for node in nodes:
        if node.interface and not node.qualifier:
            continue
        dep = as_dep(node)
        targets = [other for other in nodes if other.level > node.level]
        if not targets or any(dep in other.deps for other in nodes):
            continue
        free = [
            other for other in targets
            if not unscoped(project, dep) or not any(unscoped(project, own) for own in other.deps)
        ]
        depend(project, picks.choice(free or targets), dep)


def interface_deps(project, areas):
    return [
        Dep(cls.interface, cls.qualifier)
        for area in areas
        for cls in project.classes_of(f":core:a{area}:impl")
        if cls.interface
    ]


def use_case_levels(picks, size, roots, depth, top, deepest):
    target = depth if deepest else picks.randint(top + 2, depth)
    target = min(target, top + 2 + size - roots)
    chain = list(range(target - 2, top, -1))
    levels = [target - 1] + [min(top + 1, target - 1)] * (roots - 1) + chain
    levels += [min(top + picks.randint(0, 1), target - 2) for _ in range(size - len(levels))]
    return levels, len(chain)


def generate_feature(project, rnd, picks, index, count, areas, top):
    path = f":feature:f{index}"
    add_module(project, path, "feature", f"feature.f{index}", [":base", ":ui"])
    detail = index % 5 == 0
    size = count - 1 - (1 if detail else 0)
    cases = [
        project.add(Cls(f"F{index}UseCase{number}", path, singleton=rnd.random() < 0.2))
        for number in range(size)
    ]
    near = rnd.sample(range(areas), min(3, areas))
    wanted = [rnd.randint(1, 2) for _ in cases]
    candidates = interface_deps(project, near)
    roots = min(4, size)
    levels, chain_length = use_case_levels(picks, size, roots, project.depth, top, index == 0)
    for case, level in zip(cases, levels):
        case.level = level
    chain = [cases[0]] + cases[roots:roots + chain_length]
    for upper, lower in zip(chain, chain[1:]):
        depend(project, upper, Dep(lower.name))
    for case, amount in zip(cases, wanted):
        below = [dep for dep in candidates if level_of(project, dep) < case.level]
        if not case.deps:
            spine = [dep for dep in below if level_of(project, dep) == case.level - 1]
            depend(project, case, picks.choice(spine or below))
            amount -= 1
        below = [dep for dep in below if dep not in case.deps]
        for dep in picks.sample(below, min(amount, len(below))):
            depend(project, case, dep)
    for case in cases[roots + chain_length:]:
        consumers = [other for other in chain + cases[1:roots] if other.level > case.level]
        depend(project, picks.choice(consumers), Dep(case.name))
    if index == 0:
        depend(project, cases[0], Dep("AppPreferences"))
    model = project.add(Cls(f"F{index}ViewModel", path, "viewmodel", level=cases[0].level + 1))
    for case in cases[:roots]:
        depend(project, model, Dep(case.name))
    project.screens.append(Screen(f"F{index}Screen", path, model.name))
    if detail:
        model = project.add(Cls(f"F{index}DetailViewModel", path, "detail", level=cases[0].level + 1))
        depend(project, model, Dep(cases[0].name))
        project.screens.append(Screen(f"F{index}DetailScreen", path, model.name, 7))


def consume_rest(project, picks):
    used = {dep for cls in project.classes.values() for dep in cls.deps}
    cases = [cls for cls in project.classes.values() if "UseCase" in cls.name]
    areas = len([path for path in project.modules if path.endswith(":impl")])
    for dep in interface_deps(project, range(areas)):
        if dep not in used:
            depend(project, picks.choice([case for case in cases if case.level > level_of(project, dep)]), dep)


def screen_statistics(project, screen):
    depths = {}
    created = 0
    singletons = set()

    def depth(dep):
        binding = project.binding(dep)
        if binding is None or dep.type == "String":
            return 0
        if binding.name not in depths:
            depths[binding.name] = 1 + max(map(depth, binding.deps), default=0)
        return depths[binding.name]

    def create(binding):
        nonlocal created
        if binding.singleton:
            if binding.name in singletons:
                return
            singletons.add(binding.name)
        else:
            created += 1
        for dep in binding.deps:
            child = project.binding(dep)
            if child is not None and dep.type != "String":
                create(child)

    model = project.classes[screen.model]
    longest = depth(Dep(model.name))
    create(model)
    return longest, len(depths), created


def check_depth(size, depth):
    found = statistics(generate(size, depth))["depth_max"]
    if found != depth:
        raise SystemExit(f"the longest chain has {found} classes instead of {depth}")


def statistics(project):
    screens = [screen_statistics(project, screen) for screen in project.screens]
    depths, reachable, created = zip(*screens)
    nodes = list(project.classes.values()) + project.providers
    return {
        "depth": project.depth,
        "modules": len(project.modules),
        "module_dependencies": sum(len(module.deps) for module in project.modules.values()),
        "classes": project.injectable(),
        "screens": len(screens),
        "edges": sum(len(node.deps) for node in nodes),
        "singletons": sum(node.singleton for node in nodes),
        "depth_max": max(depths),
        "depth_median": median(depths),
        "reachable_median": median(reachable),
        "reachable_max": max(reachable),
        "created_median": median(created),
        "created_max": max(created),
        "first_screen": screens[0],
    }


class Instance:
    def __init__(self, name, children):
        self.name = name
        self.children = children


def expected_graph(project):
    singletons = {}

    def resolve(dep):
        if dep.type == "Context":
            return "Context"
        binding = project.binding(dep)
        if isinstance(binding, Provider):
            if binding.type == "String":
                return BASE_URL
            key = binding.name
            name = binding.type
        else:
            key = name = binding.name
        if binding.singleton and key in singletons:
            return singletons[key]
        instance = Instance(name, [resolve(child) for child in binding.deps])
        if binding.singleton:
            singletons[key] = instance
        return instance

    ids = {}
    lines = []

    def describe(node, depth):
        indent = " " * depth
        if isinstance(node, str):
            lines.append(indent + node)
            return
        if id(node) in ids:
            lines.append(f"{indent}^{ids[id(node)]}")
            return
        ids[id(node)] = len(ids)
        lines.append(f"{indent}#{ids[id(node)]} {node.name}")
        for child in node.children:
            describe(child, depth + 1)

    keep = []
    for screen in project.screens:
        model = project.classes[screen.model]
        children = [resolve(dep) for dep in model.deps]
        if screen.value is not None:
            children.insert(0, str(screen.value))
        keep.append(Instance(model.name, children))
    for root in keep:
        describe(root, 0)
    return "\n".join(lines) + "\n"
