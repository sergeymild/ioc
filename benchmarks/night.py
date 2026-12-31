import argparse
import os
import shutil
import subprocess
import sys
from pathlib import Path

from bench.model import SIZES
from bench.variants import ROOT, VARIANTS

DEPTH_SCENARIOS = ["--scenario", "clean", "--scenario", "constructor-parameter"]
BUILDS = [
    ["--size", "medium", "--rounds", "10"],
    ["--size", "large", "--rounds", "5"],
    ["--size", "medium", "--depth", "5", "--rounds", "10"] + DEPTH_SCENARIOS,
    ["--size", "medium", "--depth", "30", "--rounds", "10"] + DEPTH_SCENARIOS,
]


def steps(arguments):
    common = ["--resume", "--output", str(arguments.output)]
    for name in arguments.variant or []:
        common += ["--variant", name]
    builds = [["build.py"] + build + ["--settle", str(arguments.settle)] + common for build in BUILDS]
    sizes = {size: ["size.py", "--size", size] + common for size in SIZES}
    return [builds[0], sizes["medium"]] + builds[1:] + [sizes["small"], sizes["large"]]


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--variant", choices=VARIANTS, action="append")
    parser.add_argument("--settle", type=int, default=300)
    parser.add_argument("--output", type=Path, default=ROOT / "build" / "results" / "night.jsonl")
    parser.add_argument("--dry-run", action="store_true")
    arguments = parser.parse_args()
    if arguments.dry_run:
        for step in steps(arguments):
            print(" ".join(step))
        raise SystemExit
    if shutil.which("caffeinate"):
        subprocess.Popen(["caffeinate", "-i", "-w", str(os.getpid())])
    failed = []
    for step in steps(arguments):
        print(f"== {' '.join(step)}", flush=True)
        if subprocess.run([sys.executable, "-u"] + step, cwd=ROOT).returncode:
            failed.append(" ".join(step))
    print(f"failed or incomplete steps: {failed}" if failed else "all steps complete", flush=True)
    raise SystemExit(1 if failed else 0)
