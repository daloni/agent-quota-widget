#!/usr/bin/env python3
"""Check tracked files for credential-shaped strings without echoing matches."""

import re
import subprocess
import sys
from pathlib import Path, PurePosixPath

TOKEN = re.compile(
    rb"sk-ant-o[ar]t01-[A-Za-z0-9_-]{20,}|"
    rb"eyJ[A-Za-z0-9_-]{20,}\.[A-Za-z0-9_-]{20,}\.[A-Za-z0-9_-]{10,}"
)


def main():
    tracked = subprocess.check_output(["git", "ls-files", "-z"]).split(b"\0")
    failed = False
    for raw_path in filter(None, tracked):
        path = Path(raw_path.decode("utf-8", errors="surrogateescape"))
        parts = PurePosixPath(path).parts
        fixture = any(parts[i : i + 4] == ("src", "test", "resources", "fixtures")
                      for i in range(len(parts)))
        for match in TOKEN.finditer(path.read_bytes()):
            if fixture and b"FAKE" in match.group():
                continue
            print(f"Credential-shaped text in {path}", file=sys.stderr)
            failed = True
            break
    return int(failed)


if __name__ == "__main__":
    sys.exit(main())
