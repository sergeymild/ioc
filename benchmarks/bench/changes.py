from bench.model import Cls, Dep, Screen, as_dep, depend

FEATURE = ":feature:f0"


def anchor(project):
    return project.classes["F0UseCase0"]


def class_dep(project, cls):
    return next((dep for dep in cls.deps if isinstance(project.binding(dep), Cls)), None)


def used_interface(project):
    for cls in project.classes_of(FEATURE):
        for dep in cls.deps:
            if dep.type in project.interfaces and not dep.qualifier:
                if class_dep(project, implementation(project, dep.type)):
                    return dep.type


def implementation(project, interface):
    return project.binding(Dep(interface))


def add_class(project):
    cls = project.add(Cls("F0Extra", FEATURE))
    depend(project, cls, Dep(used_interface(project)))
    depend(project, anchor(project), Dep(cls.name))


def add_interface(project):
    impl = implementation(project, used_interface(project)).module
    api = impl[: -len("impl")] + "api"
    project.interfaces["ExtraService"] = api
    cls = project.add(Cls("ExtraServiceImpl", impl, interface="ExtraService"))
    other = implementation(project, used_interface(project))
    depend(project, cls, Dep(other.deps[0].type, other.deps[0].qualifier))
    depend(project, anchor(project), Dep("ExtraService"))


def second_implementation(project):
    interface = used_interface(project)
    real = implementation(project, interface)
    project.qualifiers.append("Second")
    project.add(Cls("SecondServiceImpl", real.module, interface=interface, qualifier="Second"))
    depend(project, anchor(project), Dep(interface, "Second"))


def runtime_view_model(project):
    model = project.add(Cls("F0EditViewModel", FEATURE, "detail"))
    depend(project, model, Dep(anchor(project).name))
    project.screens.append(Screen("F0EditScreen", FEATURE, model.name, 9))


def fake(project):
    project.fake = used_interface(project)


def missing_binding(project):
    project.broken = True
    project.interfaces["OrphanService"] = FEATURE
    depend(project, anchor(project), Dep("OrphanService"))


def duplicate_binding(project, module=None):
    project.broken = True
    interface = used_interface(project)
    module = module or implementation(project, interface).module
    project.add(Cls("DuplicateServiceImpl", module, interface=interface))


def duplicate_in_another_module(project):
    duplicate_binding(project, FEATURE)


def cycle(project):
    project.broken = True
    cls = implementation(project, used_interface(project))
    depend(project, project.binding(class_dep(project, cls)), Dep(cls.interface))


def activity_leak(project):
    project.broken = True
    cls = project.add(Cls("ActivityTracker", FEATURE, singleton=True))
    depend(project, cls, Dep("Activity"))
    depend(project, anchor(project), Dep(cls.name))


def deep_parameter(project):
    nodes = project.classes_of(":core:a0:impl")
    for node in nodes:
        for earlier in nodes:
            dep = as_dep(earlier)
            if earlier.level < node.level and dep not in node.deps:
                depend(project, node, dep)
                return


CHANGES = {
    "add-class": add_class,
    "add-interface": add_interface,
    "second-implementation": second_implementation,
    "runtime-view-model": runtime_view_model,
    "fake-in-test": fake,
}

MISTAKES = {
    "missing-binding": missing_binding,
    "duplicate-in-one-module": duplicate_binding,
    "duplicate-across-modules": duplicate_in_another_module,
    "cycle": cycle,
    "activity-in-singleton": activity_leak,
}
