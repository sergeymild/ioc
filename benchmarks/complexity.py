import argparse
import difflib
import re
import shutil
import sys
from collections import Counter
from pathlib import Path

from bench.changes import CHANGES
from bench.model import DEPTH, SIZES, generate, statistics
from bench.render import Framework
from bench.results import Results
from bench.variants import ROOT, VARIANTS, render

UNWRAPPED = sys.maxsize
WORD = re.compile(r"[A-Za-z_]\w*")
HARNESS = ("graph.txt", "GraphTest.kt", "Support.kt", "robolectric.properties")
ANNOTATION = re.compile(r"(?<!\w)@(?:get:)?[A-Z]\w*")


def bare(size, change=None):
    project = generate(size)
    if change:
        change(project)
    return Framework(project, UNWRAPPED).files()


def unwrapped(size, variant, change=None):
    return render(size, variant, change, width=UNWRAPPED)


def production(files):
    return {path: text for path, text in files.items() if "/src/test/" not in path}


def added(before, after):
    matcher = difflib.SequenceMatcher(None, before, after, autojunk=False)
    lines = []
    for tag, _, _, start, end in matcher.get_opcodes():
        if tag in ("replace", "insert"):
            lines += after[start:end]
    return [line for line in lines if line.strip()]


def code(text):
    return [line for line in text.splitlines() if line.strip() and not line.startswith(("import ", "package "))]


def words(text):
    return Counter(word for line in code(text) for word in WORD.findall(line))


def sources(size, variant):
    base = production(bare(size))
    files = production(unwrapped(size, variant))
    totals = {"lines": 0, "net_lines": 0, "words": 0, "imports": 0, "gradle_lines": 0, "files": 0, "annotations": 0}
    for path, text in files.items():
        original = base.get(path, "")
        lines = added(original.splitlines(), text.splitlines())
        if path.endswith(".kts"):
            totals["gradle_lines"] += len(lines)
        elif path.endswith(".kt"):
            imports = [line for line in lines if line.startswith(("import ", "package "))]
            totals["imports"] += len([line for line in imports if line.startswith("import ")])
            totals["lines"] += len(lines) - len(imports)
            totals["net_lines"] += len(code(text)) - len(code(original))
            totals["words"] += sum((words(text) - words(original)).values())
            totals["files"] += path not in base
            totals["annotations"] += len(ANNOTATION.findall(text)) - len(ANNOTATION.findall(original))
    return totals


def patch(before, after):
    parts = []
    counts = {"files": 0, "added": 0, "removed": 0}
    for path in sorted(set(before) | set(after)):
        if path.endswith(HARNESS) or before.get(path) == after.get(path):
            continue
        diff = list(difflib.unified_diff(
            before.get(path, "").splitlines(),
            after.get(path, "").splitlines(),
            f"a/{path}" if path in before else "/dev/null",
            f"b/{path}" if path in after else "/dev/null",
            lineterm="",
        ))
        parts += diff
        counts["files"] += 1
        counts["added"] += sum(line.startswith("+") and not line.startswith("+++") for line in diff)
        counts["removed"] += sum(line.startswith("-") and not line.startswith("---") for line in diff)
    return "\n".join(parts) + "\n", counts


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--size", choices=SIZES, action="append")
    parser.add_argument("--output", type=Path, default=ROOT / "results" / "complexity.jsonl")
    arguments = parser.parse_args()
    arguments.output.unlink(missing_ok=True)
    results = Results(arguments.output, False)
    for size, depth in [(size, DEPTH) for size in SIZES] + [("medium", 5), ("medium", 30)]:
        results.add("graph", size=size, **statistics(generate(size, depth)))
    for size in arguments.size or SIZES:
        classes = generate(size).injectable()
        for variant in VARIANTS:
            results.add("complexity", size=size, variant=variant, classes=classes, **sources(size, variant))
    patches = ROOT / "patches"
    if patches.exists():
        shutil.rmtree(patches)
    for variant in ["bare"] + list(VARIANTS):
        for name, change in CHANGES.items():
            if variant == "bare" and name == "fake-in-test":
                continue
            if variant == "bare":
                before, after = bare("small"), bare("small", change)
            else:
                before, after = unwrapped("small", variant), unwrapped("small", variant, change)
            text, counts = patch(before, after)
            path = patches / variant / f"{name}.patch"
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
            results.add("change", variant=variant, change=name, **counts)
