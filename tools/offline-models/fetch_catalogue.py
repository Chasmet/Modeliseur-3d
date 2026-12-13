"""Build-time only: pack all 12 audited Khronos GLBs for offline use."""
import hashlib, json, os, struct, urllib.request
from pathlib import Path
REV="e124e8d8d7330a5372bc2b4d00d39a4a9d7997ea"
MODELS={
"rigged_simple":"RiggedSimple","rigged_figure":"RiggedFigure","recursive_skeletons":"RecursiveSkeletons",
"fox_animated":"Fox","toy_car":"ToyCar","simple_instancing":"SimpleInstancing",
"alpha_blend_scene":"AlphaBlendModeTest","animated_colors_cube":"AnimatedColorsCube",
"box_animated":"BoxAnimated","cube_visibility":"CubeVisibility","box_vertex_colors":"BoxVertexColors",
"clearcoat_car_paint":"ClearCoatCarPaint"}
ROOT=Path("app/src/main/assets/catalogue")
ROOT.mkdir(parents=True,exist_ok=True)
manifest={}
for key,name in MODELS.items():
    url=f"https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Assets/{REV}/Models/{name}/glTF-Binary/{name}.glb"
    with urllib.request.urlopen(urllib.request.Request(url,headers={"User-Agent":"Sync3D-Offline-Build"}),timeout=90) as r:
        data=r.read(8_000_001)
    if not 20<=len(data)<=8_000_000: raise ValueError(f"{name}: size")
    magic,version,total,length,kind=struct.unpack_from("<5I",data)
    if (magic,version,total,kind)!=(0x46546c67,2,len(data),0x4e4f534a) or length>len(data)-20: raise ValueError(f"{name}: GLB")
    doc=json.loads(data[20:20+length])
    for entry in doc.get("buffers",[])+doc.get("images",[]):
        uri=entry.get("uri")
        if uri and not uri.startswith("data:"): raise ValueError(f"{name}: external dependency")
    path=ROOT/(key+".glb")
    part=path.with_suffix(".part")
    part.write_bytes(data);part.replace(path)
    manifest[key]={"source":url,"sha256":hashlib.sha256(data).hexdigest(),"size":len(data)}
    print(key,len(data),manifest[key]["sha256"],flush=True)
(ROOT/"manifest.json").write_text(json.dumps(manifest,indent=2)+"\n",encoding="utf-8")
print("Catalogue offline bytes:",sum(x["size"] for x in manifest.values()))
