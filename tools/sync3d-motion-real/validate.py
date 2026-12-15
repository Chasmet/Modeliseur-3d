"""Verify an exported animated GLB independently of the app."""
import hashlib
import json
import math
import struct

def require(condition, message):
    if not condition:
        raise ValueError(message)

def validate(raw):
    require(28 <= len(raw) <= 64 * 1024 * 1024, "Unexpected file size")
    require(struct.unpack_from("<4sII", raw) == (b"glTF", 2, len(raw)), "Invalid GLB header")
    chunks = []
    pos = 12
    while pos < len(raw):
        require(pos + 8 <= len(raw), "Truncated chunk header")
        size, kind = struct.unpack_from("<I4s", raw, pos)
        pos += 8
        require(size % 4 == 0 and pos + size <= len(raw), "Invalid GLB chunk length")
        chunks.append((kind, raw[pos:pos+size]))
        pos += size
    require([kind for kind, _ in chunks] == [b"JSON", b"BIN\0"], "Expected self-contained JSON and BIN")
    doc = json.loads(chunks[0][1])
    blob = chunks[1][1]
    require(doc["asset"]["version"] == "2.0", "Wrong glTF version")
    buffers = doc["buffers"]
    require(len(buffers) == 1 and not buffers[0].get("uri") and
            0 < buffers[0]["byteLength"] <= len(blob) <= buffers[0]["byteLength"] + 3,
            "Invalid embedded buffer")
    nodes = doc["nodes"]
    skins = doc["skins"]
    meshes = doc["meshes"]
    joints = set()
    for skin in skins:
        for index in skin["joints"]:
            require(type(index) == int and 0 <= index < len(nodes), "Invalid joint index")
            joints.add(index)
    require(len(joints) > 0, "No skeleton joints")
    require(any("mesh" in n and "skin" in n and 0 <= n["mesh"] < len(meshes) and
                0 <= n["skin"] < len(skins) and any(
                    {"POSITION", "JOINTS_0", "WEIGHTS_0"} <= p["attributes"].keys()
                    for p in meshes[n["mesh"]]["primitives"]) for n in nodes), "No skinned geometry")

    def get_floats(index, kind):
        a = doc["accessors"][index]
        require(a["componentType"] == 5126 and a["type"] == kind and
                not a.get("sparse"), "Unsupported animation accessor")
        view = doc["bufferViews"][a["bufferView"]]
        components = {"SCALAR":1, "VEC3":3, "VEC4":4}[kind]
        width = 4 * components
        stride = view.get("byteStride", width)
        offset = a.get("byteOffset", 0)
        base = view.get("byteOffset", 0)
        count = a["count"]
        require(view["buffer"] == 0 and 1 <= count <= 1000000 and stride >= width and
                offset >= 0 and base >= 0 and
                offset + (count-1)*stride + width <= view["byteLength"] and
                base + view["byteLength"] <= buffers[0]["byteLength"], "Animation accessor out of bounds")
        values = [struct.unpack_from("<" + "f"*components, blob, base+offset+i*stride) for i in range(count)]
        require(all(math.isfinite(x) for v in values for x in v), "Nonfinite animation sample")
        return values

    clips = doc["animations"]
    require(len(clips) == 1, "Expected exactly one explicitly selected animation")
    clip = clips[0]
    require(bool(clip.get("name")) and len(clip["channels"]) > 0, "Unnamed or empty animation")
    moving = 0
    animated_joints = set()
    duration = 0.0
    for channel in clip["channels"]:
        target = channel["target"]
        node, path = target["node"], target["path"]
        require(0 <= node < len(nodes), "Invalid animation target")
        if path not in {"rotation", "translation", "scale"}:
            continue
        sampler = clip["samplers"][channel["sampler"]]
        times = [v[0] for v in get_floats(sampler["input"], "SCALAR")]
        values = get_floats(sampler["output"], "VEC4" if path == "rotation" else "VEC3")
        interpolation = sampler.get("interpolation", "LINEAR")
        require(interpolation in {"LINEAR", "STEP", "CUBICSPLINE"}, "Invalid interpolation")
        require(len(values) == len(times) * (3 if interpolation == "CUBICSPLINE" else 1),
                "Animation sampler count mismatch")
        if interpolation == "CUBICSPLINE":
            values = values[1::3]
        require(times[0] >= 0 and all(b > a for a,b in zip(times,times[1:])), "Unordered animation times")
        duration = max(duration, times[-1])
        if node in joints:
            animated_joints.add(node)
            if len(values) >= 2 and any(any(abs(x-y)>1e-5 for x,y in zip(values[0], row)) for row in values[1:]):
                moving += 1
    require(duration > 0 and moving > 0, "No changing skeleton animation keyframes")
    return {"bytes": len(raw), "sha256": hashlib.sha256(raw).hexdigest(),
            "animation": clip["name"], "animation_count": len(clips),
            "skeleton_joints": len(joints), "animated_joints": len(animated_joints),
            "changing_joint_channels": moving, "duration_seconds": round(duration, 4),
            "channels": len(clip["channels"])}
