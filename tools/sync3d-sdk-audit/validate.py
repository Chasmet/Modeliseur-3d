"""Check the real Gradle inventory and document scope; no Data Safety assertion."""
import hashlib
import json
from pathlib import Path
import re
import sys

ROOT=Path("sdk-inventory")
data=json.loads((ROOT/"android-runtime.json").read_text())
assert data["applicationId"]=="com.sync30.sync3d"
cfg=data["configurations"]
debug,release=cfg["debugRuntimeClasspath"],cfg["releaseRuntimeClasspath"]
assert debug["components"]==release["components"], "Runtime resolution differs; investigate instead of claiming identical SDKs"
def artifact_set(config):
    return {(a["coordinate"],a["filename"],a["sha256"]) for a in config["artifacts"]}
assert artifact_set(debug)==artifact_set(release), "Different actual runtime artifacts"
expected={"com.android.billingclient:billing:8.3.0","androidx.appcompat:appcompat:1.7.0",
          "androidx.exifinterface:exifinterface:1.4.2","com.microsoft.onnxruntime:onnxruntime-android:1.22.0"}
assert expected.issubset(set(release["components"]))
assert "com.android.tools:desugar_jdk_libs:2.1.5" in cfg["coreLibraryDesugaring"]["components"]
for config in cfg.values():
    for item in config["artifacts"]:
        assert re.fullmatch(r"[a-f0-9]{64}",item["sha256"]) and item["bytes"]>0
        assert item["coordinate"] in config["components"]
        if item["filename"].endswith(".aar"):
            assert item["libraryManifest"]["state"]=="parsed", "Library manifest could not be inspected"
    assert not any(re.search(r"(^|[.:_-])(robolectric|junit|play-services-ads|firebase-analytics|facebook-android-sdk)([.:_-]|$)",a,re.I)
                   for a in config["components"]), "Unexpected test/advertising/analytics SDK name"
lock=Path("tools/viewer/package-lock.json")
lockdata=json.loads(lock.read_text())
assert lockdata["packages"]["node_modules/three"]["version"]=="0.180.0"
# Search only app-owned Java source that the public Gradle source set includes.
# A name match (or its absence) is not dynamic proof of an SDK's behavior.
patterns={
    "google_location_api":r"com\.google\.android\.gms\.location|FusedLocationProviderClient|LocationServices\.get|GeofencingClient",
    "android_location_api":r"android\.location\.|LocationManager\.get|ACCESS_(FINE|COARSE|BACKGROUND)_LOCATION",
    "datatransport_direct":r"com\.google\.android\.datatransport|TransportRuntime\.",
    "firebase_analytics_direct":r"com\.google\.firebase\.analytics|FirebaseAnalytics\.",
}
root=Path("app/src/main/java/com/chasmet/modeliseur3d")
matches={k:[] for k in patterns}
source_count=0
for path in sorted(root.rglob("*.java")):
    rel=path.relative_to(root)
    if rel.parts[0] in {"mcp","cloud"} or rel.as_posix() in {"Cloud3DActivity.java","update/UpdateWorker.java"}:
        continue
    source_count+=1
    for i,line in enumerate(path.read_text(encoding="utf-8").splitlines(),1):
        for kind,pattern in patterns.items():
            if re.search(pattern,line):
                matches[kind].append({"source":rel.as_posix(),"line":i})
relevant=[e for e in release["edges"] if re.search(r"com\.google\.android\.datatransport:|play-services-location:|play-services-places-placereport:|firebase-encoders",e["selected"])]
summary={
    "public_java_files_scanned":source_count,
    "direct_source_api_name_matches":matches,
    "resolved_transport_location_encoder_edges":relevant,
    "runtime_resolved_modules":len(release["components"]),
    "runtime_actual_artifacts":len(release["artifacts"]),
    "debug_release_identical":True,
    "three_webview_bundled_version":lockdata["packages"]["node_modules/three"]["version"],
    "viewer_lock_sha256":hashlib.sha256(lock.read_bytes()).hexdigest(),
    "permissions_declared_by_libraries_not_merged":sorted({p["name"] for a in release["artifacts"] if a["libraryManifest"] for p in a["libraryManifest"].get("permissions",[])}),
    "limitations":"Runtime dependency resolution and library manifests only. Not a signed APK/AAB, not a dynamic traffic test, and not a Data Safety or no-tracking certification. Audit final merged package and actual service flows."
}
(ROOT/"summary.json").write_text(json.dumps(summary,ensure_ascii=False,indent=2)+"\n")
print(json.dumps(summary,ensure_ascii=False,indent=2))
