import json
import platform
import re
import subprocess
import time

from bench.render import REPOSITORY, ROOT


def ioc_version():
    build = (REPOSITORY / "prototype" / "di" / "build.gradle.kts").read_text()
    version = re.search(r'version = "(.+)"', build).group(1)
    commit = output(["git", "-C", str(REPOSITORY), "log", "-1", "--format=%h", "--", "prototype/di"])
    return f"{version} ({commit})"


def output(command):
    return subprocess.run(command, capture_output=True, text=True).stdout.strip()


class Results:
    def __init__(self, path, smoke):
        self.path = path or ROOT / "build" / "results" / "measurements.jsonl"
        self.smoke = smoke
        self.path.parent.mkdir(parents=True, exist_ok=True)

    def add(self, kind, **values):
        record = {"kind": kind, **values, "smoke": self.smoke, "ioc": ioc_version(), "time": time.strftime("%Y-%m-%dT%H:%M:%S%z")}
        with self.path.open("a") as file:
            file.write(json.dumps(record) + "\n")
        return record

    def records(self, kind, **match):
        if not self.path.exists():
            return []
        version = ioc_version()
        records = [json.loads(line) for line in self.path.read_text().splitlines()]
        return [
            record for record in records
            if record["kind"] == kind and record.get("ioc") == version
            and all(record[key] == value for key, value in match.items())
        ]

    def machine(self):
        self.add(
            "machine",
            system=platform.platform(),
            cpu=output(["sysctl", "-n", "machdep.cpu.brand_string"]) or platform.processor(),
            cores=output(["sysctl", "-n", "hw.ncpu"]),
            memory=output(["sysctl", "-n", "hw.memsize"]),
            java=subprocess.run(["java", "-version"], capture_output=True, text=True).stderr.splitlines()[0],
            commit=output(["git", "-C", str(ROOT), "rev-parse", "HEAD"]),
        )
