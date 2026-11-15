"""One source of truth for Beatly versions: 1.1.1, 1.1.2, 1.1.3, ..."""
import argparse
import os
from pathlib import Path

VERSION_FILE = Path(__file__).resolve().parents[1] / "version.properties"


def read_version(path=VERSION_FILE):
    values = dict(line.strip().split("=", 1) for line in path.read_text().splitlines() if "=" in line)
    name = values["versionName"]
    parts = name.split(".")
    if len(parts) != 3 or parts[:2] != ["1", "1"] or not parts[2].isdigit():
        raise ValueError("versionName must follow 1.1.PATCH")
    code = int(values["versionCode"])
    if code < 2:
        raise ValueError("versionCode must be greater than the legacy APK's code (1)")
    return name, code


def bump(path=VERSION_FILE):
    name, code = read_version(path)
    name = "1.1." + str(int(name.split(".")[2]) + 1)
    path.write_text("versionName=" + name + "\nversionCode=" + str(code + 1) + "\n")
    return name, code + 1


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--bump", action="store_true")
    parser.add_argument("--github-env", action="store_true")
    args = parser.parse_args()
    name, code = bump() if args.bump else read_version()
    if args.github_env:
        with open(os.environ["GITHUB_ENV"], "a") as stream:
            stream.write("BEATLY_VERSION=" + name + "\nBEATLY_VERSION_CODE=" + str(code) + "\n")
    print(name + " (versionCode " + str(code) + ")")
