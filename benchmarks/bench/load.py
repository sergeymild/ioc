import os
import re
import subprocess
import time


def busy():
    if os.uname().sysname == "Darwin":
        output = subprocess.run(["top", "-l", "2", "-n", "0", "-s", "2"], capture_output=True, text=True).stdout
        idle = float(re.findall(r"([\d.]+)% idle", output)[-1])
        return round(100 - idle, 1)
    return round(100 * os.getloadavg()[0] / os.cpu_count(), 1)


def settle(limit, seconds):
    deadline = time.monotonic() + seconds
    value = busy()
    while value > limit and time.monotonic() < deadline:
        time.sleep(5)
        value = busy()
    return value
