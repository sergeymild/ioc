import argparse
import json
import statistics
from pathlib import Path

from bench.model import DEPTH, SIZES
from bench.variants import VARIANTS

SCENARIOS = ["clean", "no-change", "private-body", "new-public-class", "constructor-parameter", "new-dependency"]
DI_TASKS = ("ksp", "hilt", "Hilt", "kapt", "hashClasses", "HashClasses", "GraphAnchor", "Ioc", "ioc", "metro", "koin")


def load(paths):
    records = []
    for path in paths:
        records += [json.loads(line) for line in path.read_text().splitlines()]
    return records


def select(records, kind):
    return [record for record in records if record["kind"] == kind]


def table(head, rows):
    lines = ["| " + " | ".join(head) + " |", "|" + "---|" * len(head)]
    lines += ["| " + " | ".join(str(cell) for cell in row) + " |" for row in rows]
    return "\n".join(lines) + "\n"


def title(text, records):
    versions = ", ".join(sorted({record["ioc"] for record in records}))
    mark = " (smoke, not a result)" if any(record["smoke"] for record in records) else ""
    return f"### {text}, ioc {versions}{mark}\n"


def projects(records):
    order = list(SIZES)
    return sorted({(r["size"], r["depth"]) for r in records}, key=lambda key: (order.index(key[0]), key[1]))


def of(records, size, depth):
    return [r for r in records if r["size"] == size and r["depth"] == depth]


def project_name(size, depth):
    return size if depth == DEPTH else f"{size}, depth {depth}"


def variants(records):
    return [name for name in VARIANTS if any(record["variant"] == name for record in records)]


def spread(values, digits=1):
    if not values:
        return "-"
    median = statistics.median(values)
    return f"{median:.{digits}f} ({min(values):.{digits}f}-{max(values):.{digits}f})"


def task_group(task):
    name = task.rsplit(":", 1)[-1]
    for part in DI_TASKS:
        if part in name or task.startswith(":di:"):
            return "DI tasks"
    if "Kotlin" in name:
        return "Kotlin compile"
    if "Java" in name:
        return "Java compile"
    if "dex" in name.lower():
        return "dexing"
    return None


def counted(run):
    return run["valid"] and not run["loaded"]


def build_tables(records):
    result = []
    for size, depth in projects(records):
        own = of(records, size, depth)
        name_of_project = project_name(size, depth)
        names = variants(own)
        rows = []
        notes = []
        scenarios = [scenario for scenario in SCENARIOS if any(r["scenario"] == scenario for r in own)]
        for scenario in scenarios:
            row = [scenario]
            for name in names:
                runs = [r for r in own if r["variant"] == name and r["scenario"] == scenario]
                valid = [r for r in runs if counted(r)]
                row.append(f"{spread([r['seconds'] for r in valid])}, n={len(valid)}")
                failed = sum(not r["valid"] for r in runs)
                if failed:
                    notes.append(f"{name} {scenario}: {failed} of {len(runs)} runs failed a check, not counted")
                loaded = sum(r["loaded"] for r in runs)
                if loaded:
                    notes.append(f"{name} {scenario}: {loaded} of {len(runs)} runs on a loaded machine, not counted")
                again = sorted({task for r in valid for task in r.get("compiled", []) if "Kotlin" in task})
                if scenario == "no-change" and again:
                    notes.append(f"{name} {scenario}: compiles again with nothing changed: {', '.join(again)}")
                if any(r["configuration_cache"] == "none" for r in runs):
                    notes.append(f"{name} {scenario}: without configuration cache")
            rows.append(row)
        result.append(title(f"Build, {name_of_project}, seconds: median (min-max), valid runs", own))
        result.append(table(["scenario"] + names, rows))
        if notes:
            result.append("\n".join(f"- {note}" for note in notes) + "\n")
        groups = ["DI tasks", "Kotlin compile", "Java compile", "dexing"]
        rows = []
        for scenario in scenarios:
            for group in groups:
                row = [scenario, group]
                for name in names:
                    totals = [
                        sum(time for task, time in r["tasks"].items() if task_group(task) == group) / 1000
                        for r in own
                        if r["variant"] == name and r["scenario"] == scenario and counted(r)
                    ]
                    row.append(f"{statistics.median(totals):.1f}" if totals else "-")
                rows.append(row)
        result.append(title(f"Task time, {name_of_project}, seconds summed over modules: median", own))
        result.append(table(["scenario", "tasks"] + names, rows))
    return result


def graph_and_screen(run):
    return (run["graph_us"] + run["screen_us"]) / 1000


def startup_tables(records):
    result = []
    for size, depth in projects(records):
        own = of(records, size, depth)
        base = {r["round"]: graph_and_screen(r) for r in own if r["variant"] == "none" and r["valid"]}
        rows = []
        for name in variants(own):
            runs = [r for r in own if r["variant"] == name and r["valid"]]
            parts = ["graph_us", "activity_us", "factory_us", "view_model_us"]
            differences = [
                graph_and_screen(r) - base[r["round"]]
                for r in runs if name != "none" and r["round"] in base
            ]
            rows.append(
                [name, spread([r["total_ms"] for r in runs], 0)]
                + [spread([r[part] / 1000 for r in runs], 2) for part in parts]
                + [spread([sum(r[part] for part in parts) / 1000 for r in runs], 2), spread(differences, 2), len(runs)]
            )
        head = [
            "variant",
            "am start TotalTime",
            "Application.onCreate",
            "activity super.onCreate",
            "ViewModel factory",
            "first ViewModel",
            "these four, without Compose",
            "onCreate + activity to ViewModel, difference to none",
            "valid runs",
        ]
        result.append(title(f"Cold start, {project_name(size, depth)}, ms: median (min-max)", own))
        result.append(table(head, rows))
    return result


def size_tables(records):
    result = []
    for size in [size for size in SIZES if any(r["size"] == size for r in records)]:
        latest = {record["variant"]: record for record in records if record["size"] == size}
        base = latest.get("none")
        rows = []
        for name in variants(list(latest.values())):
            record = latest[name]
            row = [name]
            for key in ("dex", "apk", "methods", "classes"):
                delta = f" ({record[key] - base[key]:+})" if base and name != "none" else ""
                row.append(f"{record[key]}{delta}")
            rows.append(row)
        result.append(title(f"Release with R8, {size}, bytes and counts (difference to none)", list(latest.values())))
        result.append(table(["variant", "dex", "APK", "method ids", "classes"], rows))
    return result


def graph_tables(records):
    latest = {(r["size"], r["depth"]): r for r in records}
    rows = [
        [
            project_name(size, depth),
            r["classes"],
            r["edges"],
            r["module_dependencies"],
            r["singletons"],
            r["depth_max"],
            r["depth_median"],
            f"{r['reachable_median']:g} ({r['reachable_max']})",
            f"{r['created_median']:g} ({r['created_max']})",
            " / ".join(str(value) for value in r["first_screen"]),
        ]
        for (size, depth), r in ((key, latest[key]) for key in projects(records))
    ]
    head = [
        "project",
        "injectable classes",
        "edges",
        "module dependencies",
        "singletons",
        "depth, max",
        "depth, median screen",
        "classes reachable, median screen (max)",
        "non-singletons created, median screen (max)",
        "first screen: depth / reachable / created",
    ]
    return [title("Generated graph", records), table(head, rows)]


def complexity_tables(records):
    result = []
    for size in ("small", "medium", "large"):
        own = [record for record in records if record["size"] == size]
        if not own:
            continue
        rows = []
        for r in own:
            per_class = {key: f"{r[key] / r['classes']:.2f}" for key in ("lines", "words", "annotations", "net_lines")}
            rows.append([
                r["variant"],
                per_class["lines"],
                per_class["words"],
                r["lines"],
                r["words"],
                r["annotations"],
                per_class["annotations"],
                r["imports"],
                r["files"],
                r["gradle_lines"],
                r["net_lines"],
                per_class["net_lines"],
            ])
        head = [
            "variant",
            "added or changed lines per class",
            "words added per class",
            "added or changed lines",
            "words added",
            "annotations",
            "per class",
            "DI imports",
            "DI files",
            "Gradle lines",
            "net lines*",
            "per class*",
        ]
        result.append(title(f"DI-only code, {size}, {own[0]['classes']} injectable classes", own))
        result.append(table(head, rows))
        result.append("\\* Net lines depend on the layout that the generator writes.\n")
    return result


def change_tables(records):
    names = ["bare"] + variants(records)
    changes = list(dict.fromkeys(record["change"] for record in records))
    rows = []
    for change in changes:
        row = [change]
        for name in names:
            found = [r for r in records if r["variant"] == name and r["change"] == change]
            row.append(f"{found[0]['files']} / +{found[0]['added']} -{found[0]['removed']}" if found else "-")
        rows.append(row)
    return [title("Typical changes: files / lines", records), table(["change"] + names, rows)]


def mistake_tables(records):
    latest = {(record["variant"], record["mistake"]): record for record in records}
    names = variants(records)
    mistakes = list(dict.fromkeys(record["mistake"] for record in records))
    rows = [
        [mistake] + [latest[name, mistake]["found"] if (name, mistake) in latest else "-" for name in names]
        for mistake in mistakes
    ]
    result = [title("Where a mistake is found", records), table(["mistake"] + names, rows)]
    verify = [record for record in latest.values() if record.get("verify") is not None]
    if verify:
        rows = [[r["variant"], r["mistake"], "fails" if r["verify"] else "passes"] for r in verify]
        result.append(table(["variant", "mistake", "verify() unit test"], rows))
    return result


TABLES = {
    "graph": graph_tables,
    "build": build_tables,
    "startup": startup_tables,
    "size": size_tables,
    "complexity": complexity_tables,
    "change": change_tables,
    "mistake": mistake_tables,
}

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("files", nargs="+", type=Path)
    arguments = parser.parse_args()
    records = load(arguments.files)
    for kind, build in TABLES.items():
        if select(records, kind):
            print("\n".join(build(select(records, kind))))
