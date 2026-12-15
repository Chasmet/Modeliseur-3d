#!/usr/bin/env python3
"""Actual offline Sync Photo generation on a clean disposable Android emulator.

A synthetic, harmless test image is used only as input. All UI actions,
inference, saved GLB and screenshots are from the actual public debug app.
This is not a Play purchase, physical phone, moderation or release test.
"""
import argparse
import hashlib
import json
import re
import struct
import time
from pathlib import Path
from PIL import Image
import sys
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "sync3d-capture"))
from capture import (PACKAGE, PREFIX, adb, wait_until, resumed, ui, tap_node,
                     tap, find_node, normalized_text, ensure_french_license,
                     enter_trial, capture, save_diagnostics)

PICKER_PACKAGES = {"com.android.documentsui", "com.google.android.documentsui"}
FILE = "Sync3D-fixture-vase.png"

def fixture(path):
    # Reproducible, hand-created vase silhouette with a simple simulated light.
    # No person, external media, photo rights, personal data or claim of aesthetics.
    im = Image.new("RGB", (640, 640), (238, 238, 238))
    pixels = im.load()
    profile = [(0, 76), (0.25, 68), (0.40, 100), (0.58, 143),
               (0.82, 131), (1, 103)]
    for y in range(90, 550):
        t = (y - 90) / 459
        j = next(i for i in range(len(profile)-1) if profile[i][0] <= t <= profile[i+1][0])
        a,b = profile[j], profile[j+1]
        radius = round(a[1] + (b[1]-a[1])*(t-a[0])/(b[0]-a[0]))
        for x in range(320-radius, 321+radius):
            d = (x-320)/radius
            light = 0.60 + 0.40*max(0, 1-abs(d+0.35))
            pixels[x,y] = tuple(round(v*light) for v in (74, 152, 177))
    im.save(path)

def picker_node(labels, exact=True):
    _, tree = ui()
    for n in tree.iter("node"):
        if n.get("package") not in PICKER_PACKAGES or n.get("enabled") != "true":
            continue
        vals = [normalized_text(n.get("text", "")), normalized_text(n.get("content-desc", ""))]
        if any((v == normalized_text(label) if exact else normalized_text(label) in v)
               for v in vals for label in labels):
            return n
    return None

def picker_wait(labels, exact=True, timeout=30):
    return wait_until(lambda: (n,) if (n := picker_node(labels, exact)) is not None else None,
                      timeout=timeout)[0]

def fixture_node():
    # Android 35 DocumentsUI grid exposes the actual file's accessible name as
    # "filename, size, date", not a bare filename. Match the precise leading
    # name and separator, never the separate "Preview the file ..." icon.
    _, tree = ui()
    target = normalized_text(FILE)
    candidates=[]
    for n in tree.iter("node"):
        if n.get("package") not in PICKER_PACKAGES or n.get("enabled") != "true":
            continue
        if n.get("resource-id","").endswith(":id/preview_icon"):
            continue
        text=normalized_text(n.get("text",""))
        desc=normalized_text(n.get("content-desc",""))
        if text == target or desc == target or desc.startswith(target+","):
            candidates.append(n)
    if len(candidates) != 1:
        return None
    return candidates[0]


def wait_fixture(timeout=55):
    return wait_until(lambda: (n,) if (n := fixture_node()) is not None else None,
                      timeout=timeout)[0]


def select_photo():
    # Use the real Android Storage Access Framework. No injected activity result,
    # no bypass of the app permissions, no test-only app modification.
    tap(text="Choisir la photo")
    wait_until(lambda: any(n.get("package") in PICKER_PACKAGES for n in ui()[1].iter("node")), timeout=60)
    direct = fixture_node()
    if direct is not None:
        tap_node(direct)
    else:
        roots = picker_wait(["Show roots", "Open navigation drawer", "Afficher les racines",
                             "Ouvrir le tiroir de navigation"], exact=False)
        tap_node(roots)
        downloads = picker_wait(["Downloads", "Téléchargements"], exact=True)
        tap_node(downloads)
        tap_node(wait_fixture(timeout=60))
    wait_until(lambda: resumed("Offline3DActivity"), timeout=90)
    find_node(text="1 / 1 image prête")

def confirm_offline(out, phase):
    # Settings flags alone are not authoritative (Wi-Fi has airplane-specific
    # states; mobile_data may use subscription-specific keys). Android's real
    # ConnectivityService must have no active default network. Preserve the
    # observed state even when the proof fails; never continue on a guess.
    def inspect():
        mode = adb("shell", "settings", "get", "global", "airplane_mode_on").strip()
        dump = adb("shell", "dumpsys", "connectivity", timeout=30)
        status = re.search(r"^\s*Active default network:\s*(\S+)\s*$", dump, re.M)
        observed = {
            "airplane_mode_on": mode,
            "active_default_network": status.group(1) if status else None,
            "wifi_on": adb("shell", "settings", "get", "global", "wifi_on").strip(),
            "mobile_data": adb("shell", "settings", "get", "global", "mobile_data").strip(),
        }
        (out / ("network-" + phase + ".json")).write_text(
            json.dumps(observed, indent=2) + "\n", encoding="utf-8")
        (out / ("connectivity-" + phase + ".txt")).write_text(dump, encoding="utf-8")
        if mode == "1" and status and status.group(1).lower() == "none":
            return observed
        return None
    return wait_until(inspect, timeout=90, pause=3)


def run_as(*args, binary=False, timeout=40):
    return adb("exec-out", "run-as", PACKAGE, *args, timeout=timeout, binary=binary)

def find_completed_model():
    try:
        rows = run_as("ls", "files/cloud_models").splitlines()
    except Exception:
        return None
    ids = [row[:-4] for row in rows if re.fullmatch(r"[a-f0-9]{32}\.glb", row)]
    if not ids:
        return None
    if len(ids) != 1:
        raise RuntimeError("Unexpected count of newly generated models")
    return ids[0]

def validate_glb(raw, sidecar):
    if len(raw) < 1024 or len(raw)>64*1024*1024:
        raise RuntimeError("Unexpected GLB size")
    magic, version, declared = struct.unpack_from("<4sII", raw)
    if (magic, version, declared) != (b"glTF", 2, len(raw)):
        raise RuntimeError("Malformed GLB header")
    jsonlen, typ = struct.unpack_from("<I4s", raw, 12)
    if typ != b"JSON" or 20+jsonlen > len(raw):
        raise RuntimeError("Malformed JSON chunk")
    gltf = json.loads(raw[20:20+jsonlen])
    if gltf.get("asset",{}).get("version") != "2.0":
        raise RuntimeError("Wrong glTF asset version")
    if sidecar.get("engine") != "TripoSR" or sidecar.get("reconstructionMode") != "single-image" or sidecar.get("inputViews") != 1 or sidecar.get("localOnly") is not True:
        raise RuntimeError("Actual generation did not attest the requested local TripoSR route")
    if sidecar.get("requestedQuality") != 0 or sidecar.get("effectiveQuality") != 0:
        raise RuntimeError("The actual provenance did not confirm the requested preview quality")
    idx = 20+jsonlen
    if idx+8 > len(raw):
        raise RuntimeError("Missing embedded binary chunk")
    binlen, bintype = struct.unpack_from("<I4s",raw,idx)
    if bintype != b"BIN\x00" or idx+8+binlen != len(raw):
        raise RuntimeError("Malformed BIN chunk")
    accessors = gltf.get("accessors",[])
    triangles=0
    for mesh in gltf.get("meshes",[]):
        for primitive in mesh.get("primitives",[]):
            if primitive.get("mode", 4)!=4:
                continue
            pos=accessors[primitive["attributes"]["POSITION"]]
            if pos["type"]!="VEC3" or pos["count"]<3:
                raise RuntimeError("Missing geometric positions")
            count=accessors[primitive["indices"]]["count"] if "indices" in primitive else pos["count"]
            if count%3:
                raise RuntimeError("Invalid triangle index count")
            triangles+=count//3
    if triangles<1:
        raise RuntimeError("No generated triangles")
    if not gltf.get("images") or not gltf.get("textures"):
        raise RuntimeError("Missing generated texture")
    return triangles

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk",required=True,type=Path)
    parser.add_argument("--out",required=True,type=Path)
    parser.add_argument("--commit",required=True)
    args=parser.parse_args()
    args.out.mkdir(parents=True,exist_ok=True)
    if adb("shell","getprop","ro.kernel.qemu").strip()!="1" or adb("shell","getprop","ro.product.cpu.abi").strip()!="x86_64":
        raise RuntimeError("Refusing non-disposable-architecture device")
    if not re.fullmatch(r"[a-f0-9]{40}",args.commit):
        raise RuntimeError("Invalid commit")
    state={"package":PACKAGE,"commit":args.commit,"variant":"debug x86_64 Android emulator",
           "fixture":"synthetic vase; no personal data","success":False,"images":[]}
    try:
        if PACKAGE in adb("shell","pm","list","packages",PACKAGE):
            raise RuntimeError("Expected a fresh emulator")
        pic=args.out/FILE
        fixture(pic)
        state["fixture_sha256"]=hashlib.sha256(pic.read_bytes()).hexdigest()
        adb("shell","wm","size","1080x1920")
        adb("shell","wm","density","420")
        for key in ("window_animation_scale","transition_animation_scale","animator_duration_scale"):
            adb("shell","settings","put","global",key,"0")
        adb("shell","input","keyevent","KEYCODE_WAKEUP")
        adb("shell","wm","dismiss-keyguard")
        if "Success" not in adb("install",str(args.apk.resolve()),timeout=180):
            raise RuntimeError("Installation failed")
        adb("shell","cmd","locale","set-app-locales",PACKAGE,"--user","0","--locales","fr")
        # No network for actual generation; fail closed if airplane mode and
        # absence of a default network cannot be verified. No personal device.
        adb("shell","cmd","connectivity","airplane-mode","enable")
        adb("shell","svc","wifi","disable")
        adb("shell","svc","data","disable")
        state["offline_before_ui"]=confirm_offline(args.out, "before-ui")
        adb("shell","mkdir","-p","/sdcard/Download")
        adb("push",str(pic.resolve()),"/sdcard/Download/"+FILE)
        adb("shell","am","start","-W","-n",PACKAGE+"/"+PREFIX+"StudioHubActivity")
        wait_until(lambda:resumed("billing.LicenseActivity"),timeout=90)
        ensure_french_license()
        enter_trial()
        wait_until(lambda:resumed("StudioHubActivity"))
        tap(resource="hubCreate")
        wait_until(lambda:resumed("HomeActivity"))
        tap(resource="quickSingle")
        wait_until(lambda:resumed("Offline3DActivity"))
        find_node(text="Sync Photo · 1 image")
        # Select quality while the empty form actually shows its spinner.
        # After import, rotation/mirror controls expand the scroll content and
        # hide the same spinner below the fold. Verify the selected label.
        tap(text="Équilibré · conseillé")
        tap(text="Rapide · aperçu")
        find_node(text="Rapide · aperçu")
        select_photo()
        capture(args.out,state["images"],"01-sync-photo-input","Offline3DActivity",expected_text="1 / 1 image prête")
        state["offline_before_compute"]=confirm_offline(args.out,"before-compute")
        started=time.monotonic()
        tap(text="Générer sur ce téléphone")
        # Wait for the actual atomically persisted result; do not make a fake GLB.
        model=wait_until(find_completed_model,timeout=1200,pause=8)
        state["generation_seconds"]=round(time.monotonic()-started,2)
        raw=run_as("cat","files/cloud_models/"+model+".glb",binary=True,timeout=120)
        sidecar=wait_until(lambda: json.loads(run_as("cat","files/cloud_models/"+model+".glb.json")),
                           timeout=40,pause=1)
        state["offline_after_compute"]=confirm_offline(args.out,"after-compute")
        state["triangles"]=validate_glb(raw,sidecar)
        state["glb_bytes"]=len(raw)
        state["glb_sha256"]=hashlib.sha256(raw).hexdigest()
        state["provenance"]={k:sidecar.get(k) for k in ("engine","reconstructionMode","localOnly","inputViews","effectiveQuality","textureWidth","textureHeight","method","preExportMs")}
        (args.out/"generated-test.glb").write_bytes(raw)
        (args.out/"generated-provenance.json").write_text(json.dumps(sidecar,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")
        capture(args.out,state["images"],"02-sync-photo-resultat","Offline3DActivity",expected_text="Modèle prêt")
        tap(text="Sync Vue")
        capture(args.out,state["images"],"03-sync-photo-glb","CloudModelViewerActivity",expected_text="triangles · Pince pour zoomer")
        state["offline_after_viewer"]=confirm_offline(args.out,"after-viewer")
        state["success"]=True
    except Exception as exc:
        state["error"]=str(exc)
        save_diagnostics(args.out)
        raise
    finally:
        (args.out/"generation-proof.json").write_text(json.dumps(state,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")
if __name__=="__main__":
    main()
