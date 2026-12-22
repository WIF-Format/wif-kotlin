#!/usr/bin/env python3
"""Checks every malformed-file expected result against expected.schema.json.

Run from the repository root:  python3 tools/check-expected-schema.py
Needs the jsonschema package:  pip install jsonschema
"""
import glob
import json
import os
import sys

import jsonschema

FOLDER = os.path.join("wif", "src", "jvmTest", "resources", "malformed")


def main() -> int:
    with open(os.path.join(FOLDER, "expected.schema.json"), encoding="utf-8") as f:
        schema = json.load(f)
    jsonschema.Draft202012Validator.check_schema(schema)
    validator = jsonschema.Draft202012Validator(schema)

    files = sorted(glob.glob(os.path.join(FOLDER, "*.expected.json")))
    if not files:
        print(f"No .expected.json files found in {FOLDER}")
        return 1
    problems = 0
    for path in files:
        with open(path, encoding="utf-8") as f:
            document = json.load(f)
        for error in validator.iter_errors(document):
            problems += 1
            print(f"{os.path.basename(path)}: {error.json_path}: {error.message}")
    print(f"Checked {len(files)} files against the schema: {problems} problems.")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
