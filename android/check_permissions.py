"""Check the signed APK, including permissions added by transitive dependencies."""
import re
import sys
from pathlib import Path

def verify(report):
    match = re.search(r"^package: ([\w.]+)\s*$", report, re.M)
    if not match:
        raise ValueError("Missing APK package name")
    internal = match.group(1) + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
    for line in report.splitlines():
        if line.strip().startswith("uses-permission"):
            if line.strip() != f"uses-permission: name='{internal}'":
                raise ValueError(f"Unexpected permission in signed APK: {line}")

if __name__ == "__main__":
    verify(Path(sys.argv[1]).read_text(encoding="utf-8"))
