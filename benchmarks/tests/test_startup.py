import unittest
from pathlib import Path

from startup import parse_start

RECORDED = Path(__file__).parent / "recorded"
COLD = (RECORDED / "cold_start.txt").read_text()
HOT = (RECORDED / "hot_start.txt").read_text()
LOG = (RECORDED / "logcat.txt").read_text()


class ParseStartTest(unittest.TestCase):
    def test_reads_a_cold_start(self):
        values, reason = parse_start(COLD, LOG)

        self.assertEqual(
            {
                "graph_us": 130,
                "activity_us": 137,
                "factory_us": 86,
                "view_model_us": 275,
                "screen_us": 102477,
                "total_ms": 229,
                "state": "COLD",
            },
            values,
        )
        self.assertIsNone(reason)

    def test_rejects_a_start_of_a_running_app(self):
        _, reason = parse_start(HOT, LOG)

        self.assertEqual("launch state HOT", reason)

    def test_reports_a_missing_mark(self):
        values, reason = parse_start(COLD, LOG.replace("viewModel=", "other="))

        self.assertEqual("missing view_model_us", reason)
        self.assertNotIn("view_model_us", values)

    def test_reports_a_launch_without_a_time(self):
        _, reason = parse_start(COLD.replace("TotalTime: 229\n", ""), LOG)

        self.assertEqual("missing total_ms", reason)


if __name__ == "__main__":
    unittest.main()
