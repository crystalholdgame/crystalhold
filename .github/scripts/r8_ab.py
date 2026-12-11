#!/usr/bin/env python3
"""A/B on an emulator: the same app without R8 (plain) and with R8 (r8test). Both are debuggable test variants.
Measures cold-start time, memory after a minute, and the code size. Emulator numbers are noisy: look at the trend only.
Usage: r8_ab.py <plain.apk> <r8test.apk>
"""
import os
import re
import statistics
import subprocess
import sys
import time
import zipfile

PKG = "com.crystalhold.td"


def adb(*args, timeout=240):
    return subprocess.run(["adb", *args], capture_output=True, text=True, timeout=timeout).stdout


def pss_mb():
    out = adb("shell", "dumpsys", "meminfo", PKG)
    m = re.search(r"TOTAL PSS:\s+(\d+)", out) or re.search(r"^\s*TOTAL\s+(\d+)", out, re.M)
    return round(int(m.group(1)) / 1024) if m else None


def measure(label, apk):
    adb("uninstall", PKG)
    print(adb("install", "-r", "-g", apk).strip())
    times = []
    for i in range(5):
        adb("shell", "am", "force-stop", PKG)
        time.sleep(3)
        out = adb("shell", "am", "start", "-W", "-n", PKG + "/.MainActivity")
        m = re.search(r"TotalTime:\s*(\d+)", out)
        times.append(int(m.group(1)) if m else -1)
        time.sleep(25 if i < 4 else 70)   # the last start stays up for a minute, then memory is read
    mem = pss_mb()
    with zipfile.ZipFile(apk) as z:
        dex = sum(i.file_size for i in z.infolist() if re.fullmatch(r"classes\d*\.dex", i.filename))
        res = sum(i.file_size for i in z.infolist() if i.filename.startswith("res/") or i.filename == "resources.arsc")
    return {"label": label, "times": times, "median": statistics.median(times), "pss": mem,
            "dex_mb": round(dex / 1048576, 1), "res_kb": round(res / 1024), "apk_mb": round(os.path.getsize(apk) / 1048576, 1)}


plain = measure("plain (no R8)", sys.argv[1])
r8 = measure("R8", sys.argv[2])
print("\n%-16s %-34s %-10s %-10s %-9s %-9s" % ("variant", "cold start ms (5 runs)", "median", "PSS MB", "dex MB", "apk MB"))
for r in (plain, r8):
    print("%-16s %-34s %-10s %-10s %-9s %-9s" % (r["label"], r["times"], r["median"], r["pss"], r["dex_mb"], r["apk_mb"]))
print("\nresources inside the APK: plain %d KB, R8 %d KB" % (plain["res_kb"], r8["res_kb"]))
