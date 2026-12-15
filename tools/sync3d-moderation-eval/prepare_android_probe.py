#!/usr/bin/env python3
"""Create test-APK-only candidate and benign tensors with desktop reference values."""
import argparse
import hashlib
import json
from pathlib import Path
import numpy as np
from evaluate_candidate import download, evaluate, fixtures, tensor, MODEL_SHA, MODEL_BYTES

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out",type=Path,required=True)
    args=parser.parse_args()
    args.out.mkdir(parents=True,exist_ok=True)
    weights=download()
    reference=evaluate(weights)
    (args.out/"candidate.onnx").write_bytes(weights)
    images=fixtures()
    records=[]
    for i, item in enumerate(reference["results"]):
        matrix=tensor(images[item["fixture"]],item["preprocessing"])
        raw=np.asarray(matrix,dtype="<f4").tobytes(order="C")
        name=f"input-{i:02d}.f32"
        assert len(raw)==3*384*384*4
        (args.out/name).write_bytes(raw)
        records.append(dict(item,file=name,sha256=hashlib.sha256(raw).hexdigest()))
    assert len(records)==12
    (args.out/"probe.json").write_text(json.dumps({
        "model_sha256":MODEL_SHA,"model_bytes":MODEL_BYTES,
        "type":"technical benign Android inference probe; not production",
        "cases":records
    },indent=2)+"\n",encoding="utf-8")
    print("Prepared 12 benign exact tensors, reference scores, and verified candidate for test APK only.")

if __name__=="__main__":
    main()
