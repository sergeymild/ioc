import os
import re
import subprocess
import time

from bench.render import ROOT

HOME = ROOT / "build" / "gradle-home"
RESTART = ("Starting a Gradle Daemon", "running out of JVM")
TASK = re.compile(r"^> Task (\S+)(?: (UP-TO-DATE|FROM-CACHE|NO-SOURCE|SKIPPED|FAILED))?$", re.M)


def environment():
    result = dict(os.environ)
    result["GRADLE_USER_HOME"] = str(HOME)
    return result


class Build:
    def __init__(self, code, output, seconds):
        self.code = code
        self.output = output
        self.seconds = seconds
        self.tasks = {path: state or "EXECUTED" for path, state in TASK.findall(output)}

    def restarted(self):
        return self.code == -1 or any(sign in self.output for sign in RESTART)

    def executed(self):
        return [path for path, state in self.tasks.items() if state == "EXECUTED"]


def gradle(directory, arguments, log=None, limit=3600, workers=4):
    workers = min(workers, int(os.environ.get("BENCH_WORKERS", workers)))
    command = [
        str(ROOT / "gradlew"),
        "-p",
        str(directory),
        "--console=plain",
        f"--max-workers={workers}",
    ] + arguments
    if os.environ.get("BENCH_MAVEN_MIRROR"):
        command += ["--init-script", str(ROOT / "bench" / "mirror.gradle")]
    start = time.monotonic()
    process = subprocess.Popen(command, env=environment(), stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    try:
        output = process.communicate(timeout=limit)[0]
        code = process.returncode
    except subprocess.TimeoutExpired:
        stop()
        process.kill()
        output = process.communicate()[0] + f"\nhung: stopped after {limit} seconds"
        code = -1
    seconds = time.monotonic() - start
    if log:
        log.parent.mkdir(parents=True, exist_ok=True)
        log.write_text(output)
    return Build(code, output, seconds)


def stop():
    subprocess.run([str(ROOT / "gradlew"), "--stop"], env=environment(), cwd=ROOT, capture_output=True)


def errors(output):
    if "\nhung: stopped" in output:
        return [output.rsplit("\n", 1)[-1]]
    lines = [
        line.strip() for line in output.splitlines()
        if line.startswith("e:") or "error:" in line or "[ksp]" in line or "[Dagger/" in line
    ]
    if lines:
        return lines
    start = output.find("* What went wrong:")
    return output[start:start + 1500].splitlines() if start >= 0 else []
