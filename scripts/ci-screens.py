#!/usr/bin/env python3
"""CI: installs the APK on a running emulator, walks the main screens and saves screenshots.

usage: ci-screens.py <apk> <out-dir>
Best effort: a screen that cannot be reached is noted in out-dir/report.txt, never a failure.
A crash (FATAL EXCEPTION for the app) is recorded in report.txt and crash.txt.
"""
import os, re, subprocess, sys, time, xml.etree.ElementTree as ET

# debug builds are com.rta.app.debug (applicationIdSuffix); the real id is read after install
PKG = "com.rta.app"
ACT = f"{PKG}/com.iris.localai.ui.MainActivity"
apk, out = sys.argv[1], sys.argv[2]
os.makedirs(out, exist_ok=True)
report = []


def adb(*a, check=False, timeout=120):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=timeout)
    if check and r.returncode != 0:
        raise RuntimeError(r.stderr.decode(errors="replace"))
    return r.stdout.decode(errors="replace")


def shot(name):
    path = os.path.join(out, name + ".png")
    with open(path, "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout)
    report.append(f"shot {name}")


def nodes():
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
    xml = adb("shell", "cat", "/sdcard/ui.xml")
    try:
        root = ET.fromstring(xml[xml.index("<?xml"):] if "<?xml" in xml else xml)
    except Exception:
        return []
    return list(root.iter("node"))


def tap_text(*patterns, wait=2.5):
    for n in nodes():
        label = (n.get("text") or "") + "|" + (n.get("content-desc") or "")
        if any(re.search(p, label) for p in patterns):
            m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds", ""))
            if m:
                x1, y1, x2, y2 = map(int, m.groups())
                adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
                time.sleep(wait)
                report.append(f"tap {patterns[0]} -> {label[:40]}")
                return True
    report.append(f"MISS {patterns}")
    return False


def dismiss():
    # system "isn't responding" dialogs, tours, permission prompts, what's-new sheets
    for _ in range(5):
        if not tap_text(r"^(Wait|等待|跳過|略過|知道了|稍後|以後再說|關閉|允許|Allow|Skip|Got it|Not now|Close)\|", wait=1.5):
            break


def top():
    out = adb("shell", "dumpsys", "activity", "activities")
    m = re.search(r"(?:topResumedActivity|mResumedActivity)[^\n]*", out)
    return m.group(0).strip() if m else "?"


def launch(extra=None):
    adb("shell", "am", "force-stop", PKG)
    cmd = ["shell", "am", "start", "-W", "-n", ACT]
    if extra:
        cmd += ["--es", "iris.quick", extra]
    report.append("start: " + adb(*cmd).strip().replace("\n", " | ")[:300])
    time.sleep(8)
    dismiss()
    report.append("top: " + top())


def crashed():
    open(os.path.join(out, "logcat.txt"), "w").write(adb("logcat", "-d", "-t", "3000")[-60000:])
    log = adb("logcat", "-d", "-b", "crash")
    if PKG in log or "com.iris.localai" in log:
        open(os.path.join(out, "crash.txt"), "w").write(log[-20000:])
        return True
    return False


try:
    # let the launcher settle after boot (it ANRs on a cold emulator), then clear its dialog
    time.sleep(40)
    dismiss()
    # the emulator's Pixel Launcher keeps hanging (its "isn't responding" dialog covers the app); the app is
    # started directly with am start, so turn the launcher off
    report.append("launcher off: " + adb("shell", "pm", "disable-user", "--user", "0", "com.google.android.apps.nexuslauncher").strip()[:80])
    adb("shell", "am", "force-stop", "com.google.android.apps.nexuslauncher")
    time.sleep(3)
    dismiss()
    report.append("install: " + adb("install", "-r", "-g", apk, timeout=300).strip()[-200:])
    pkgs = [l.split(":", 1)[1].strip() for l in adb("shell", "pm", "list", "packages", "com.rta.app").splitlines() if ":" in l]
    if pkgs:
        PKG = sorted(pkgs, key=len)[-1]
        ACT = f"{PKG}/com.iris.localai.ui.MainActivity"
    report.append("package: " + PKG)
    report.append("abi: " + adb("shell", "getprop", "ro.product.cpu.abilist").strip())
    adb("shell", "cmd", "locale", "set-app-locales", PKG, "--locales", "zh-TW")
    adb("logcat", "-c")
    for mode in ("light", "dark"):
        adb("shell", "cmd", "uimode", "night", "yes" if mode == "dark" else "no")
        adb("shell", "pm", "clear", PKG) if mode == "light" else None
        adb("shell", "cmd", "locale", "set-app-locales", PKG, "--locales", "zh-TW")
        launch()
        shot(f"{mode}-01-start")
        if tap_text(r"^開始使用\|", r"^Get started\|"):
            shot(f"{mode}-02-after-start")
            if mode == "light":
                # walk the whole 新手引導 (spotlight tour), one screenshot per step
                for i in range(40):
                    if tap_text(r"^下一步\|", wait=2.5):
                        shot(f"light-02-tour-{i + 2:02d}")
                    else:
                        tap_text(r"^完成\|")
                        break
        dismiss()
        shot(f"{mode}-03-home")
        launch("toolbox")
        dismiss()
        shot(f"{mode}-04-toolbox")
        if tap_text(r"掃描"):
            shot(f"{mode}-05-scan")
            adb("shell", "input", "keyevent", "BACK"); time.sleep(2)
        if tap_text(r"決策"):
            shot(f"{mode}-06-decide")
            adb("shell", "input", "keyevent", "BACK"); time.sleep(2)
        if tap_text(r"音樂"):
            shot(f"{mode}-07-music")
            adb("shell", "input", "keyevent", "BACK"); time.sleep(2)
        if tap_text(r"^語音\|"):
            shot(f"{mode}-07b-voice")
            adb("shell", "input", "keyevent", "BACK"); time.sleep(2)
        if tap_text(r"^影片\|"):
            shot(f"{mode}-07c-video")
            adb("shell", "input", "swipe", "540", "1800", "540", "600", "300"); time.sleep(1.5)
            shot(f"{mode}-07d-video-bottom")
            adb("shell", "input", "keyevent", "BACK"); time.sleep(2)
        launch()
        dismiss()
        if tap_text(r"^設定\|", r"\|設定$", r"Settings"):
            shot(f"{mode}-08-settings")
            adb("shell", "input", "swipe", "500", "1800", "500", "300", "400"); time.sleep(1.5)
            if tap_text(r"關於"):
                shot(f"{mode}-09-about")
                adb("shell", "input", "swipe", "500", "1800", "500", "300", "400"); time.sleep(1.5)
                shot(f"{mode}-10-about-bottom")
        if crashed():
            report.append("CRASH (see crash.txt)")
            break
except Exception as e:  # noqa: BLE001
    report.append(f"ERROR {e}")
finally:
    crashed()
    open(os.path.join(out, "report.txt"), "w").write("\n".join(report) + "\n")
    print("\n".join(report))
