#!/usr/bin/env python3
"""Real offline Android Motion export through the UI and system document picker."""
import argparse
import json
import re
import sys
import time
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"sync3d-capture"))
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"sync3d-generation"))
from capture import (PACKAGE, PREFIX, adb, wait_until, resumed, ui, tap_node, tap,
                     find_node, ensure_french_license, enter_trial, capture, save_diagnostics)
from generate import confirm_offline, picker_wait, PICKER_PACKAGES
from validate import validate

FILENAME = "Sync3D-motion-proof.glb"
TARGET = "/sdcard/Download/" + FILENAME

def picker_edit():
    _, tree = ui()
    matches = [n for n in tree.iter("node") if n.get("package") in PICKER_PACKAGES
               and n.get("class") == "android.widget.EditText" and n.get("enabled") == "true"]
    return (matches[0],) if len(matches) == 1 else None

def save_document(out):
    wait_until(lambda: any(n.get("package") in PICKER_PACKAGES for n in ui()[1].iter("node")), timeout=90)
    # Choose the local Downloads root using the actual Android picker.
    tap_node(picker_wait(["Show roots", "Open navigation drawer", "Afficher les racines",
                          "Ouvrir le tiroir de navigation"], exact=False))
    tap_node(picker_wait(["Downloads", "Téléchargements"], exact=True))
    edit = wait_until(picker_edit, timeout=40)[0]
    tap_node(edit)
    # Select existing filename using the actual field's current length.
    adb("shell", "input", "keyevent", "KEYCODE_MOVE_END")
    for _ in edit.get("text", ""):
        adb("shell", "input", "keyevent", "KEYCODE_DEL")
    adb("shell", "input", "text", FILENAME)
    wait_until(lambda: (n[0].get("text") == FILENAME) if (n:=picker_edit()) else False, timeout=30)
    (out/"save-picker.xml").write_text(ui()[0], encoding="utf-8")
    tap_node(picker_wait(["Save", "Enregistrer"], exact=True, timeout=45))
    wait_until(lambda: resumed("AnimationStudioActivity"), timeout=90)
    find_node(text="Copie animée enregistrée.")
    wait_until(lambda: adb("shell", "test", "-s", TARGET) == "", timeout=30)

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", required=True, type=Path)
    parser.add_argument("--out", required=True, type=Path)
    parser.add_argument("--commit", required=True)
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    if adb("shell","getprop","ro.kernel.qemu").strip() != "1" or adb("shell","getprop","ro.product.cpu.abi").strip() != "x86_64":
        raise RuntimeError("Only a disposable x86_64 emulator is allowed")
    if not re.fullmatch(r"[a-f0-9]{40}", args.commit):
        raise RuntimeError("Invalid source commit")
    state = {"package":PACKAGE,"commit":args.commit,"variant":"debug x86_64 Android emulator",
             "fixture":"bundled Robot demo; single selected movement","success":False,"images":[]}
    try:
        if PACKAGE in adb("shell","pm","list","packages", PACKAGE):
            raise RuntimeError("Expected a fresh emulator")
        adb("shell","wm","size","1080x1920")
        adb("shell","wm","density","420")
        for key in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
            adb("shell","settings","put","global",key,"0")
        adb("shell","input","keyevent","KEYCODE_WAKEUP")
        adb("shell","wm","dismiss-keyguard")
        if "Success" not in adb("install", str(args.apk.resolve()), timeout=180):
            raise RuntimeError("Installation failed")
        adb("shell","cmd","locale","set-app-locales",PACKAGE,"--user","0","--locales","fr")
        adb("shell","cmd","connectivity","airplane-mode","enable")
        adb("shell","svc","wifi","disable")
        adb("shell","svc","data","disable")
        state["offline_before_ui"] = confirm_offline(args.out,"before-ui")
        adb("shell","am","start","-W","-n",PACKAGE+"/"+PREFIX+"StudioHubActivity")
        wait_until(lambda: resumed("billing.LicenseActivity"), timeout=90)
        ensure_french_license()
        enter_trial()
        wait_until(lambda: resumed("StudioHubActivity"))
        tap(resource="hubAnimate")
        wait_until(lambda: resumed("AnimationStudioActivity"), timeout=90)
        find_node(text="Exporter GLB · 74")
        capture(args.out,state["images"],"01-sync-motion-ready","AnimationStudioActivity",expected_text="Exporter GLB · 74")
        tap(text="Sync Manuel")
        tap(text="Garder uniquement ce mouvement")
        capture(args.out,state["images"],"02-sync-motion-single","AnimationStudioActivity",expected_text="Exporter GLB · 1")
        state["offline_before_export"] = confirm_offline(args.out,"before-export")
        started=time.monotonic()
        # The previous real screenshot showed just 43 px at the bottom of the
        # screen. Do not treat a partially clipped accessibility node as usable.
        export_button = find_node(text="Exporter GLB · 1")
        bounds = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", export_button.get("bounds", ""))
        if not bounds:
            raise RuntimeError("Export button has no measurable visible bounds")
        x1, y1, x2, y2 = map(int, bounds.groups())
        state["export_button_bounds_px"] = [x1, y1, x2, y2]
        if x2 <= x1 or y2 - y1 < 100 or y2 > 1920:
            raise RuntimeError("Export button is clipped on the 420 dpi emulator")
        tap_node(export_button)
        save_document(args.out)
        raw=adb("exec-out","cat",TARGET,binary=True,timeout=90)
        state["glb"]=validate(raw)
        state["export_seconds_including_save"]=round(time.monotonic()-started,2)
        (args.out/"animated-test.glb").write_bytes(raw)
        state["offline_after_export"]=confirm_offline(args.out,"after-export")
        capture(args.out,state["images"],"03-sync-motion-saved","AnimationStudioActivity",expected_text="Copie animée enregistrée.")
        state["success"]=True
    except Exception as exc:
        state["error"]=str(exc)
        save_diagnostics(args.out)
        raise
    finally:
        (args.out/"motion-proof.json").write_text(json.dumps(state,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")

if __name__=="__main__":
    main()
