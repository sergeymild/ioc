import unittest
from argparse import Namespace

from bench.gradle import Build
from build import missing, problem


def run(number, valid, loaded):
    return {"variant": "ioc", "scenario": "clean", "round": number, "valid": valid, "loaded": loaded}


class MissingTest(unittest.TestCase):
    def test_counts_only_valid_runs_of_a_quiet_machine(self):
        records = [run(0, True, False), run(1, True, True), run(2, False, False)]
        arguments = Namespace(rounds=3, scenario=["clean"])

        self.assertEqual([("ioc", "clean", 1), ("ioc", "clean", 2)], missing(records, ["ioc"], arguments))


class ProblemTest(unittest.TestCase):
    def test_rejects_a_build_of_a_new_daemon(self):
        build = Build(0, "Starting a Gradle Daemon, 1 stopped Daemons could not be reused\n", 1.0)

        self.assertEqual("the Gradle daemon restarted", problem("no-change", build))

    def test_rejects_a_build_of_a_daemon_that_ran_out_of_memory(self):
        build = Build(0, "The Daemon will expire after the build after running out of JVM Metaspace.\n", 1.0)

        self.assertEqual("the Gradle daemon restarted", problem("no-change", build))

    def test_accepts_a_build_of_a_running_daemon(self):
        self.assertIsNone(problem("no-change", Build(0, "BUILD SUCCESSFUL in 1s\n", 1.0)))


if __name__ == "__main__":
    unittest.main()
