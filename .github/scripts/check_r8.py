#!/usr/bin/env python3
"""Fail the build if R8 broke the JavaScript bridge (window.AndroidApp.*).

WebView finds bridge methods by name at run time and only accepts methods that still carry @JavascriptInterface.
So every `@JavascriptInterface public ... name(...)` in MainActivity.java must still exist in the release dex under
the same name with the annotation. Usage:
    check_r8.py <release.apk> <dexdump> <MainActivity.java> <mapping.txt>
"""
import os
import re
import subprocess
import sys
import tempfile
import zipfile

apk, dexdump, source, mapping = sys.argv[1:5]

# 1. the names the game can call, straight from the source
src = open(source, encoding="utf-8").read()
expected = set(re.findall(r"@JavascriptInterface\s+public\s+[\w<>\[\]]+\s+(\w+)\s*\(", src))
if len(expected) < 20:
    sys.exit("check_r8: found only %d bridge methods in the source - the pattern no longer matches?" % len(expected))

# 2. the same methods as they are in the optimized dex files
found = set()
total_dumped = 0
with tempfile.TemporaryDirectory() as tmp:
    with zipfile.ZipFile(apk) as z:
        dex_names = sorted(n for n in z.namelist() if re.fullmatch(r"classes\d*\.dex", n))
        z.extractall(tmp, dex_names)
    for name in dex_names:
        out = subprocess.run([dexdump, "-a", os.path.join(tmp, name)], capture_output=True, text=True, check=True).stdout
        total_dumped += len(out)
        current = None
        for line in out.splitlines():
            m = re.match(r"\s*Annotations on method #\d+ '([^']+)'", line)
            if m:
                current = m.group(1)
                continue
            if re.match(r"\s*(Annotations on|Class #|Direct methods|Virtual methods)", line):
                current = None
                continue
            if current and "Landroid/webkit/JavascriptInterface;" in line:
                found.add(current)

print("bridge methods in source:", len(expected), "| annotated methods found in the release dex:", len(found))
if total_dumped == 0 or not found:
    sys.exit("check_r8: dexdump showed no annotations at all - R8 dropped RuntimeVisibleAnnotations, or dexdump -a is not supported")
missing = sorted(expected - found)
if missing:
    print("MISSING (renamed, removed or lost the annotation):", ", ".join(missing))
    sys.exit(1)

# 3. R8 really ran and wrote its mapping (needed to read crash reports)
if not os.path.isfile(mapping) or os.path.getsize(mapping) < 1000:
    sys.exit("check_r8: mapping.txt is missing or empty - was R8 switched off?")
renamed = sum(1 for l in open(mapping, encoding="utf-8") if " -> " in l and not l.startswith("#"))
print("mapping.txt entries:", renamed)
print("OK: all %d bridge methods survived R8" % len(expected))
