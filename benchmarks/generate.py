import argparse

from bench.model import DEPTH, SIZES, generate, statistics
from bench.variants import ROOT, VARIANTS, label, render, write_project

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--size", choices=SIZES, default="small")
    parser.add_argument("--variant", choices=VARIANTS, action="append")
    parser.add_argument("--depth", type=int, default=DEPTH)
    arguments = parser.parse_args()
    print(statistics(generate(arguments.size, arguments.depth)))
    for variant in arguments.variant or VARIANTS:
        directory = write_project(
            label(arguments.size, arguments.depth), variant, render(arguments.size, variant, depth=arguments.depth)
        )
        print(directory.relative_to(ROOT))
