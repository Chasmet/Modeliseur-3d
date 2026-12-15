#!/usr/bin/env python3
"""Real adb screenshots of the public app on a disposable Android emulator.

No screenshots generated, composited, or edited. No personal device may be targeted.
An incomplete capture run must never be treated as a complete store listing.
"""
import argparse
import hashlib
import json
import re
import struct
import subprocess
import time
import unicodedata
import xml.etree.ElementTree as ET
from pathlib import Path

PACKAGE = "com.sync30.sync3d"
PREFIX = "com.chasmet.modeliseur3d."
SERIAL = "emulator-5554"


def adb(*args, timeout=45, binary=False):
    return subprocess.check_output(["adb", "-s", SERIAL, *args], timeout=timeout,
                                   text=not binary, stderr=subprocess.STDOUT)


def wait_until(fn, timeout=60, pause=2):
    stop = time.monotonic() + timeout
    last = None
    while time.monotonic() < stop:
        try:
            result = fn()
            if result:
                return result
        except (subprocess.SubprocessError, ET.ParseError, OSError, RuntimeError) as exc:
            last = exc
        time.sleep(pause)
    raise RuntimeError(f"Expected state not reached: {last}")


def resumed(activity):
    state = adb("shell", "dumpsys", "activity", "activities")
    target = PACKAGE + "/" + PREFIX + activity
    return any(target in line and ("mResumedActivity" in line or "topResumedActivity" in line or
                                   "ResumedActivity" in line) for line in state.splitlines())


def ui():
    adb("shell", "rm", "-f", "/sdcard/sync3d-capture.xml")
    adb("shell", "uiautomator", "dump", "/sdcard/sync3d-capture.xml", timeout=55)
    xml = adb("exec-out", "cat", "/sdcard/sync3d-capture.xml", timeout=10)
    return xml, ET.fromstring(xml)


def normalized_text(value):
    return unicodedata.normalize("NFKC", value).replace("’", "'").casefold()


def node_matches(n, resource=None, text=None):
    if n.get("package") != PACKAGE:
        return False
    if resource and n.get("resource-id", "").rsplit(":id/", 1)[-1] != resource:
        return False
    if text and normalized_text(text) not in normalized_text(n.get("text", "") + " " + n.get("content-desc", "")):
        return False
    return True


def find_node(resource=None, text=None):
    def find():
        _, tree = ui()
        return next((n for n in tree.iter("node") if node_matches(n, resource, text)
                     and n.get("enabled") == "true"), None)
    # Element objects without children evaluate false. Return a tuple instead.
    return wait_until(lambda: (n,) if (n := find()) is not None else None, timeout=150)[0]


def tap_node(node):
    m = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds", ""))
    if not m:
        raise RuntimeError("No visible bounds for requested control")
    x1, y1, x2, y2 = map(int, m.groups())
    if x2 <= x1 or y2 <= y1 or x2 > 1080 or y2 > 1920:
        raise RuntimeError("Control is outside capture viewport")
    adb("shell", "input", "tap", str((x1+x2)//2), str((y1+y2)//2))


def tap(resource=None, text=None):
    tap_node(find_node(resource, text))


def ensure_french_license():
    # A successful locale command is not sufficient: confirm the actual text.
    _, tree = ui()
    nodes = list(tree.iter("node"))
    if any(node_matches(n,text="Sync3D · Licence") for n in nodes):
        return
    language = next((n for n in nodes if node_matches(n,text="Language")
                     and n.get("class")=="android.widget.Button" and n.get("enabled")=="true"),None)
    if language is None:
        raise RuntimeError("French license text absent; verified language button not found")
    tap_node(language)
    tap(text="Français")
    wait_until(lambda: resumed("billing.LicenseActivity"))
    find_node(text="Sync3D · Licence")


def enter_trial():
    # The license is a ScrollView, and the trial button may be below the fold
    # at this density. Find it from the real hierarchy; never tap a guessed button.
    for attempt in range(5):
        if not resumed("billing.LicenseActivity"):
            raise RuntimeError("License activity no longer in foreground")
        _, tree = ui()
        nodes = list(tree.iter("node"))
        button = next((n for n in nodes if node_matches(n, text="Continuer l’essai")
                       and n.get("enabled") == "true"), None)
        if button is not None:
            tap_node(button)
            return
        scroll = next((n for n in nodes if n.get("package")==PACKAGE
                       and n.get("scrollable")=="true"), None)
        if scroll is None:
            time.sleep(2)
            continue
        bounds = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", scroll.get("bounds",""))
        if bounds is None:
            break
        x1,y1,x2,y2 = map(int,bounds.groups())
        if not (0 <= x1 < x2 <= 1080 and 0 <= y1 < y2 <= 1920 and y2-y1 > 120):
            break
        x=(x1+x2)//2
        adb("shell","input","swipe",str(x),str(y1+int((y2-y1)*0.82)),
            str(x),str(y1+int((y2-y1)*0.23)),"450")
        time.sleep(1)
    raise RuntimeError("French trial button not reachable in verified license hierarchy")


def save_diagnostics(out):
    # Diagnostic material, never accepted as listing PNGs or part of the manifest.
    for name, supplier in (
            ("diagnostic-window.txt",lambda: adb("shell","dumpsys","window","windows")),
            ("diagnostic-activities.txt",lambda: adb("shell","dumpsys","activity","activities")),
            ("diagnostic-ui.xml",lambda: ui()[0]),
            ("diagnostic-screen.png",lambda: adb("exec-out","screencap","-p",binary=True))):
        try:
            value=supplier()
            if isinstance(value,bytes): (out/name).write_bytes(value)
            else: (out/name).write_text(value,encoding="utf-8")
        except Exception as exc:
            print(f"Diagnostic {name} unavailable: {type(exc).__name__}",flush=True)


def go_back(activity):
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    wait_until(lambda: resumed(activity))


def capture(out, records, name, activity, expected_resource=None, expected_text=None):
    wait_until(lambda: resumed(activity), timeout=90)
    if expected_resource or expected_text:
        find_node(expected_resource, expected_text)
    time.sleep(2)
    if not resumed(activity):
        raise RuntimeError("App changed activity before screenshot")
    xml, _ = ui()
    raw = adb("exec-out", "screencap", "-p", binary=True)
    if not resumed(activity):
        raise RuntimeError("App changed activity during screenshot")
    if len(raw) < 10000 or raw[:8] != b"\x89PNG\r\n\x1a\n" or raw[12:16] != b"IHDR":
        raise RuntimeError("Invalid or very small screenshot")
    width, height = struct.unpack(">II", raw[16:24])
    if (width, height) != (1080, 1920):
        raise RuntimeError(f"Unexpected screen dimensions {width}x{height}")
    from PIL import Image
    import io
    with Image.open(io.BytesIO(raw)) as im:
        im.verify()
    with Image.open(io.BytesIO(raw)) as im:
        if len(im.convert("RGB").resize((64, 64)).getcolors(4096) or []) < 12:
            raise RuntimeError("Screenshot appears blank")
    digest = hashlib.sha256(raw).hexdigest()
    if any(r["sha256"] == digest for r in records):
        raise RuntimeError("Duplicate screenshot")
    (out / f"{name}.png").write_bytes(raw)
    (out / f"{name}.xml").write_text(xml, encoding="utf-8")
    records.append({"file": f"{name}.png", "activity": activity, "width": width,
                    "height": height, "sha256": digest})
    print(f"Captured {name}.png ({activity}): {digest}", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", required=True, type=Path)
    parser.add_argument("--out", required=True, type=Path)
    parser.add_argument("--commit", required=True)
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    if adb("shell", "getprop", "ro.kernel.qemu").strip() != "1":
        raise RuntimeError("Refusing non-emulator device")
    if adb("shell", "getprop", "ro.product.cpu.abi").strip() != "x86_64":
        raise RuntimeError("Refusing unexpected emulator architecture")
    if not re.fullmatch(r"[a-f0-9]{40}", args.commit):
        raise RuntimeError("Missing source commit")
    records = []
    error = None
    try:
        # Only a fresh CI emulator; never clear or replace a personal package.
        if PACKAGE in adb("shell", "pm", "list", "packages", PACKAGE):
            raise RuntimeError("Expected a fresh emulator without Sync3D")
        adb("shell", "wm", "size", "1080x1920")
        adb("shell", "wm", "density", "420")
        for key in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
            adb("shell", "settings", "put", "global", key, "0")
        adb("shell", "input", "keyevent", "KEYCODE_WAKEUP")
        adb("shell", "wm", "dismiss-keyguard")
        installed = adb("install", str(args.apk.resolve()), timeout=180)
        if "Success" not in installed:
            raise RuntimeError("App installation not confirmed")
        adb("shell", "cmd", "locale", "set-app-locales", PACKAGE, "--user", "0", "--locales", "fr")
        locale = adb("shell", "cmd", "locale", "get-app-locales", PACKAGE, "--user", "0")
        if not re.search(r"\bfr\b", locale):
            raise RuntimeError("French app locale not confirmed")
        adb("shell", "am", "start", "-W", "-n", PACKAGE + "/" + PREFIX + "StudioHubActivity")
        wait_until(lambda: resumed("billing.LicenseActivity"), timeout=90)
        ensure_french_license()
        enter_trial()
        capture(args.out, records, "01-atelier-motion-accueil", "StudioHubActivity",
                expected_resource="hubCreate")
        find_node(text="Sync Atelier")
        tap(resource="hubCreate")
        capture(args.out, records, "02-atelier-creation", "HomeActivity",
                expected_resource="quickSingle", expected_text="Sync Photo")
        tap(resource="quickSingle")
        capture(args.out, records, "03-sync-photo", "Offline3DActivity", expected_text="Sync Photo")
        go_back("HomeActivity")
        tap(resource="quickFusion")
        capture(args.out, records, "04-sync-fusion", "Offline3DActivity", expected_text="Sync Fusion")
        go_back("HomeActivity")
        tap(resource="tabOpenAssetsButton")
        capture(args.out, records, "05-sync-collection", "Asset3DActivity",
                expected_resource="assetStatusText", expected_text="259 assets libres")
        # Actually open the first locally bundled asset through the catalog and
        # wait for the viewer to report rendered geometry, not only its title.
        tap(resource="assetDownloadButton", text="Ouvrir le GLB local")
        capture(args.out, records, "06-sync-vue-modele-local", "CloudModelViewerActivity",
                expected_text="triangles · Pince pour zoomer")
        go_back("Asset3DActivity")
        go_back("HomeActivity")
        go_back("StudioHubActivity")
        tap(resource="hubAnimate")
        # A screenshot of the actual WebView, not proof of animation or model export.
        capture(args.out, records, "07-sync-motion", "AnimationStudioActivity", expected_text="Sync Motion")
        if len(records) != 7:
            raise RuntimeError("Incomplete screenshot set")
    except Exception as exc:
        error = str(exc)
        save_diagnostics(args.out)
        raise
    finally:
        metadata = {"package": PACKAGE, "commit": args.commit, "variant": "debug x86_64 emulator",
                    "locale": "fr", "complete": error is None and len(records) == 7,
                    "capture_error": error, "images": records}
        (args.out / "capture-manifest.json").write_text(json.dumps(metadata, ensure_ascii=False, indent=2)+"\n",
                                                       encoding="utf-8")


if __name__ == "__main__":
    main()
