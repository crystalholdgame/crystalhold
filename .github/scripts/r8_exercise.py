#!/usr/bin/env python3
"""Runtime test of the R8 build on an emulator (CI only).

Installs the r8test APK (release R8 settings, debuggable), connects to the game page through Chrome DevTools and
  1. calls every JavaScript-bridge method from inside the real WebView (the way the game does),
  2. makes the Firebase / Billing / Ads / Play Core code run (the libraries R8 could break),
  3. plays levels from every part of the game, simulating a wave in each (loads the models on demand).
After every step it checks the app is still alive and its log has no NoSuchMethodError / ClassNotFound / crash.
Usage: r8_exercise.py <r8test.apk>
"""
import json
import re
import subprocess
import sys
import time
import urllib.request

from websocket import create_connection, WebSocketTimeoutException

PKG = "com.crystalhold.td"
BAD = re.compile(r"NoSuchMethodError|NoSuchFieldError|ClassNotFoundException|NoClassDefFoundError|VerifyError|"
                 r"IncompatibleClassChangeError|AbstractMethodError|FATAL EXCEPTION|is not a function")
results = []   # (name, ok, detail)


def adb(*args, timeout=240):
    return subprocess.run(["adb", *args], capture_output=True, text=True, timeout=timeout).stdout


def pid():
    out = adb("shell", "pidof", PKG).split()
    return out[0] if out else None


def record(name, ok, detail=""):
    results.append((name, ok, detail))
    print(("PASS " if ok else "FAIL ") + name + ((" - " + str(detail)[:300]) if detail else ""), flush=True)


def pss_mb():
    out = adb("shell", "dumpsys", "meminfo", PKG)
    m = re.search(r"TOTAL PSS:\s+(\d+)", out) or re.search(r"^\s*TOTAL\s+(\d+)", out, re.M)
    return round(int(m.group(1)) / 1024) if m else None


def health(step):
    """The app must still run and its own log must be clean."""
    p = pid()
    if not p:
        print(adb("logcat", "-d", "-t", "400"))
        record(step + " (app alive)", False, "the app is gone - crash or killed")
        return False
    bad = [l for l in adb("logcat", "-d", "--pid=" + p).splitlines() if BAD.search(l)]
    if bad:
        record(step + " (log clean)", False, bad[0])
        return False
    return True


class CDP:
    def __init__(self, url):
        self.ws = create_connection(url, timeout=120, suppress_origin=True)  # DevTools refuses a browser Origin header
        self.n = 0
        self.js_errors = []   # real exceptions in the page
        self.console_errors = []

    def _event(self, m):
        meth, p = m.get("method"), m.get("params", {})
        if meth == "Runtime.exceptionThrown":
            d = p["exceptionDetails"]
            self.js_errors.append((d.get("exception", {}).get("description") or d.get("text", ""))[:300])
        elif meth == "Runtime.consoleAPICalled" and p.get("type") == "error":
            self.console_errors.append(" ".join(str(a.get("value", a.get("description", ""))) for a in p.get("args", []))[:200])

    def send(self, method, **params):
        self.n += 1
        i = self.n
        self.ws.send(json.dumps({"id": i, "method": method, "params": params}))
        while True:
            m = json.loads(self.ws.recv())
            if m.get("id") == i:
                return m
            self._event(m)

    def ev(self, expr, await_promise=False):
        r = self.send("Runtime.evaluate", expression=expr, returnByValue=True, awaitPromise=await_promise)
        res = r.get("result", {})
        if "exceptionDetails" in res:
            d = res["exceptionDetails"]
            raise RuntimeError((d.get("exception", {}).get("description") or d.get("text", ""))[:300])
        return res.get("result", {})

    def val(self, expr):
        return self.ev(expr).get("value")

    def pump(self, secs):
        end = time.time() + secs
        self.ws.settimeout(0.5)
        try:
            while time.time() < end:
                try:
                    self._event(json.loads(self.ws.recv()))
                except WebSocketTimeoutException:
                    pass
        finally:
            self.ws.settimeout(120)


def ensure_main():
    """Close an ad / consent screen if one covers the game (never press BACK on the game itself)."""
    for _ in range(25):
        top = adb("shell", "dumpsys", "activity", "activities")
        line = next((l for l in top.splitlines() if "ResumedActivity" in l), "")
        if PKG + "/.MainActivity" in line or not line:
            return
        adb("shell", "input", "keyevent", "KEYCODE_BACK")
        time.sleep(3)


def connect():
    adb("logcat", "-c")
    print(adb("shell", "am", "start", "-W", "-n", PKG + "/.MainActivity"))
    t = time.time()
    while not pid() and time.time() - t < 40:
        time.sleep(1)
    p = pid()
    if not p:
        record("start", False, "the app did not start")
        return None
    sock = None
    for _ in range(120):
        m = re.search(r"@(webview_devtools_remote_%s)\b" % p, adb("shell", "cat", "/proc/net/unix"))
        if m:
            sock = m.group(1)
            break
        time.sleep(1)
    if not sock:
        record("devtools socket", False, "WebView DevTools not reachable")
        return None
    adb("forward", "tcp:9222", "localabstract:" + sock)
    targets = json.load(urllib.request.urlopen("http://127.0.0.1:9222/json", timeout=15))
    page = next((t for t in targets if t.get("type") == "page" and "appassets" in t.get("url", "")), None) \
        or next(t for t in targets if t.get("type") == "page")
    cdp = CDP(page["webSocketDebuggerUrl"])
    cdp.send("Runtime.enable")
    cdp.send("Log.enable")
    return cdp


def main(apk):
    print(adb("install", "-r", "-g", apk))
    cdp = connect()
    if not cdp:
        return 1

    # ---- 0. the game boots in the optimized app -----------------------------------------------------------------
    booted = False
    for _ in range(180):
        try:
            if cdp.val("window.__booted===true"):
                booted = True
                break
        except Exception:
            pass
        time.sleep(1)
    record("game page booted (menu is up)", booted)
    if not booted:
        print("page JS errors:", cdp.js_errors[:5])
        return 1
    print("PSS after boot (MB):", pss_mb())

    # ---- 1. every bridge method, called from inside the WebView -------------------------------------------------
    kinds = {"bool": ("boolean",), "str": ("string", "null"), "num": ("number",), None: ("undefined",)}
    calls = [
        ("isAdFree()", "bool"), ("removeAdsPrice()", "str"), ("prices()", "str"), ("owned()", "str"), ("takeGems()", "num"),
        ("privacyRequired()", "bool"), ("safeMode()", "bool"), ("diag()", "str"), ("loadCopy()", "str"), ("country()", "str"),
        ("gameMuted(false)", None), ("logEvent('r8_test','{\"a\":1}')", None),
        ("saveCopy(localStorage.getItem('kristal-td-2')||'')", None), ("bootStep(6)", None), ("bootOk()", None),
        ("safeOff()", None),
    ]
    for expr, kind in calls:
        name = "bridge " + expr.split("(")[0]
        try:
            r = cdp.ev("AndroidApp." + expr)
            typ = "null" if r.get("subtype") == "null" else r.get("type")
            record(name, typ in kinds[kind], "returned %s %s" % (typ, str(r.get("value", ""))[:80]))
        except Exception as e:
            record(name, False, e)
        health(name)

    # ---- 2. library code paths: Firebase, Billing, Ads, UMP, Play Core -------------------------------------------
    cdp.ev("window.__lbRes=null;window.__lbTok=function(){window.__lbRes=Array.prototype.slice.call(arguments);}")
    try:
        cdp.ev("AndroidApp.lbTokens('r8test')")
        got = None
        for _ in range(40):
            cdp.pump(1)
            got = cdp.val("window.__lbRes")
            if got:
                break
        record("Firebase auth + App Check (callback came back)", bool(got),
               "uid present: %s, id token present: %s" % (bool(got and got[1]), bool(got and got[2])) if got else "no callback in 40 s")
    except Exception as e:
        record("Firebase auth + App Check", False, e)
    health("lbTokens")

    for expr in ["requestReview()", "completeUpdate()", "privacyOptions()", "buyRemoveAds()", "buy('hero_fire')",
                 "interstitial()", "rewarded('r8')"]:
        name = "library path " + expr.split("(")[0]
        try:
            cdp.ev("AndroidApp." + expr)
            cdp.pump(6)
            ensure_main()
            ok = health(name)
            record(name, ok)
        except Exception as e:
            record(name, False, e)
    cdp.pump(2)
    print("PSS after bridge + libraries (MB):", pss_mb())

    # ---- 3. play levels from every part of the game (models are loaded on demand) --------------------------------
    cdp.ev("S.unlocked=100;save()")
    sim = ("(()=>{G.gold=5000;const ty=['archer','cannon','frost','lightning','ballista','mortar'];"
           "for(let k=0;k<6&&k<G.plots.length;k++){const p=G.plots[k];if(!G.tmap[p.r*COLS+p.c])addTower(ty[k%6],p.c,p.r,1);}"
           "startWave();for(let i=0;i<600;i++)update(1/20);"
           "return JSON.stringify({L:G.L,wave:G.wave,en:G.enemies.length,lives:G.lives,towers:G.towers.length,"
           "heapMB:Math.round((performance.memory||{usedJSHeapSize:0}).usedJSHeapSize/1048576)});})()")
    for L in [0, 1, 9, 29, 49, 74, 99, 100]:
        name = "play level %d" % (L + 1)
        try:
            cdp.ev("startLevel(%d)" % L)
            ready = False
            for _ in range(120):
                cdp.pump(1)
                # level 10 first shows a one-time "squad gift" pop-up and only starts after "later" is pressed
                cdp.val("(()=>{const b=document.querySelector('[data-a=\"later\"]');if(b&&b.offsetParent){b.click();return 1}return 0})()")
                if cdp.val("typeof G!=='undefined'&&!!G&&G.L===%d&&!G.demo" % L):
                    ready = True
                    break
            if not ready:
                record(name, False, "level did not start in 120 s")
                continue
            info = cdp.val(sim)
            record(name, True, info)
            cdp.ev("toMenu&&toMenu('menu')")
            cdp.pump(1)
        except Exception as e:
            record(name, False, e)
        if not health(name):
            break
    print("PSS after the levels (MB):", pss_mb())

    # ---- 4. last: reload the page the way the start-up watchdog does ----------------------------------------------
    try:
        cdp.ev("AndroidApp.clearWebCache()")
        cdp.send("Page.reload")
        back = False
        for _ in range(150):
            try:
                if cdp.val("window.__booted===true"):
                    back = True
                    break
            except Exception:
                pass
            time.sleep(1)
        record("reload after clearWebCache (game boots again)", back)
    except Exception as e:
        record("reload after clearWebCache", False, e)
    health("final")

    # ---- summary ------------------------------------------------------------------------------------------------
    cdp.pump(1)
    print("\npage exceptions (JavaScript): %d" % len(cdp.js_errors), cdp.js_errors[:5])
    print("page console errors (informational): %d" % len(cdp.console_errors), cdp.console_errors[:8])
    if cdp.js_errors:
        record("no uncaught JavaScript exceptions in the page", False, cdp.js_errors[0])
    failed = [r for r in results if not r[1]]
    print("\n==== %d checks, %d failed ====" % (len(results), len(failed)))
    for n, ok, d in failed:
        print("FAILED:", n, "-", str(d)[:200])
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1]))
