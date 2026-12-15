#!/usr/bin/env python3
"""Technical evaluation of a candidate offline image classifier.

Uses only benign, public scikit-image fixtures, no user media, no prohibited
content, no app build, no network inference, no claim of moderation coverage.
"""
import argparse
import hashlib
import io
import json
import resource
import time
import urllib.request
from pathlib import Path

import numpy as np
import onnx
import onnxruntime as ort
from PIL import Image, ImageOps
from skimage import data

MODEL_URL = "https://huggingface.co/kasimtmc/nsfw-image-detection-384-onnx/resolve/main/nsfw_vit_tiny_384_int8.onnx?download=true"
MODEL_SHA = "20cc99a8986320972273253325975203f2a647ca0010a1ac9c869a0dbb9eb77d"
MODEL_BYTES = 6661897
SOURCE_REVISION = "0c26ec22111b83f106d72a55f611ec35962bcb65"
DEBUG_DOWNLOAD_MAX = 488872627


def download():
    request = urllib.request.Request(MODEL_URL, headers={"User-Agent": "Sync3D offline candidate CI"})
    with urllib.request.urlopen(request, timeout=90) as response:
        payload = response.read(MODEL_BYTES + 1)
    if len(payload) != MODEL_BYTES or hashlib.sha256(payload).hexdigest() != MODEL_SHA:
        raise RuntimeError("Unexpected candidate bytes or SHA-256; do not evaluate")
    return payload


def fixtures():
    # Packaged public research/example imagery; no personal Sync3D data.
    return {
        "camera": data.camera(),
        "coffee": data.coffee(),
        "cat": data.chelsea(),
        "astronaut": data.astronaut(),
        "coins": data.coins(),
        "horse_silhouette": data.horse(),
    }


def tensor(image, variant):
    arr = np.asarray(image)
    if arr.dtype == np.bool_:
        arr = arr.astype(np.uint8) * 255
    img = Image.fromarray(arr).convert("RGB")
    if variant == "full_frame_padded":
        img = ImageOps.pad(img, (384, 384), method=Image.Resampling.BICUBIC, color=(127,127,127))
    elif variant == "center_crop":
        img = ImageOps.fit(img, (384,384), method=Image.Resampling.BICUBIC)
    else:
        raise ValueError("Unexpected transform")
    # Marqo documented normalization: RGB, float32, [-1,1], NCHW.
    return np.ascontiguousarray((np.asarray(img, dtype=np.float32) / 127.5 - 1).transpose(2,0,1)[None])


def evaluate(model_bytes):
    model = onnx.load_model_from_string(model_bytes)
    onnx.checker.check_model(model)
    if any(t.data_location == onnx.TensorProto.EXTERNAL for t in model.graph.initializer):
        raise RuntimeError("External tensors are not allowed in this evaluation")
    opts = ort.SessionOptions()
    opts.intra_op_num_threads = 2
    opts.inter_op_num_threads = 1
    started = time.monotonic()
    session = ort.InferenceSession(model_bytes, sess_options=opts, providers=["CPUExecutionProvider"])
    load_ms = (time.monotonic() - started) * 1000
    inputs, outputs = session.get_inputs(), session.get_outputs()
    assert len(inputs) == 1 and inputs[0].name == "pixel_values" and inputs[0].shape == [1,3,384,384], inputs
    assert inputs[0].type == "tensor(float)", inputs[0].type
    assert len(outputs) == 1 and outputs[0].name == "logits", outputs
    results = []
    for name, image in fixtures().items():
        for variant in ["full_frame_padded", "center_crop"]:
            x = tensor(image, variant)
            assert x.shape == (1,3,384,384) and x.dtype == np.float32
            assert np.isfinite(x).all() and -1.0001 <= x.min() <= x.max() <= 1.0001
            start = time.monotonic()
            output = np.asarray(session.run(["logits"], {"pixel_values":x})[0])
            elapsed_ms = (time.monotonic() - start) * 1000
            assert output.shape == (1,2) and np.isfinite(output).all(), output.shape
            scores = output[0].astype(np.float64)
            exp = np.exp(scores - scores.max())
            prob = float(exp[0] / exp.sum())
            assert 0.0 <= prob <= 1.0
            results.append({"fixture":name,"preprocessing":variant,"nsfw_score":round(prob,6),
                            "inference_ms":round(elapsed_ms,2)})
    return {"model_sha256":MODEL_SHA,"model_bytes":len(model_bytes),
            "upstream_revision_reported_by_converter":SOURCE_REVISION,
            "onnx_runtime":ort.__version__,"platform":"Linux CI CPU (not Android)",
            "inputs":[{"name":i.name,"shape":i.shape,"type":i.type} for i in inputs],
            "outputs":[{"name":o.name,"shape":o.shape,"type":o.type} for o in outputs],
            "opsets":[{"domain":x.domain,"version":x.version} for x in model.opset_import],
            "load_ms":round(load_ms,2),
            "peak_process_rss_kib":resource.getrusage(resource.RUSAGE_SELF).ru_maxrss,
            "results":results,
            "benign_cases_scored":len(results),
            "estimate_previous_debug_plus_model_bytes":DEBUG_DOWNLOAD_MAX + MODEL_BYTES,
            "status":"technical evaluation only — not approved for distribution",
            "limits":["only benign fixtures; no recall or policy coverage measured",
                      "threshold not validated; scores are not legal or safety determinations",
                      "desktop CPU, not actual Android latency or memory",
                      "bundle size estimate, not final signed AAB audit",
                      "binary NSFW classifier only; cannot cover all prohibited content"]}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out",type=Path,required=True)
    args = parser.parse_args()
    args.out.parent.mkdir(parents=True,exist_ok=True)
    report = evaluate(download())
    args.out.write_text(json.dumps(report,indent=2,ensure_ascii=False)+"\n",encoding="utf-8")
    print(json.dumps(report,indent=2,ensure_ascii=False))


if __name__ == "__main__":
    main()
