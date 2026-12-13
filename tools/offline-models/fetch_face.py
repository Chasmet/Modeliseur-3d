"""Reproduce the ONNX port of the pinned Google MediaPipe Face Mesh (468).
Build time only. No TensorFlow, extra native library or network call on Android.
"""
import hashlib
from pathlib import Path
import time
import urllib.request

DIR = Path('app/src/main/assets/models')
SOURCE = 'https://storage.googleapis.com/mediapipe-assets/face_landmark.tflite'
ORIGINAL = '1055cb9d4a9ca8b8c688902a3a5194311138ba256bcc94e336d8373a5f30c814'
FINAL = {'face_mesh_468.onnx': ('900ddb0198ee7c17d018d1920d85ba886031fcb3521bf8327c2335dd5fd6be6b', 2426662)}


def checked_download():
    for attempt in range(4):
        try:
            with urllib.request.urlopen(SOURCE, timeout=60) as response:
                data = response.read(1242399)
            if hashlib.sha256(data).hexdigest() != ORIGINAL:
                raise ValueError('Empreinte Face Mesh incorrecte.')
            return data
        except OSError:
            if attempt == 3:
                raise
            time.sleep(2**attempt)


def convert(data):
    import numpy as np
    import onnx
    import tflite as tf
    from onnx import helper as h, numpy_helper as arrays
    if hashlib.sha256(data).hexdigest() != ORIGINAL:
        raise ValueError('Modèle inattendu.')
    model = tf.Model.GetRootAsModel(data, 0)
    graph = model.Subgraphs(0)
    weights, nodes, constants = {}, [], []

    def name(index):
        return 'v' + str(index)

    def buffer(index, dtype):
        t = graph.Tensors(index)
        b = model.Buffers(t.Buffer()).DataAsNumpy()
        return np.frombuffer(b, dtype).reshape(t.ShapeAsNumpy())

    def options(op, cls):
        obj = cls()
        table = op.BuiltinOptions()
        obj.Init(table.Bytes, table.Pos)
        return obj

    def init(index, value):
        constants.append(arrays.from_array(np.ascontiguousarray(value), name(index)))

    # Only the seven operators of this exact model are supported. Keep NCHW
    # throughout the graph, including TFLite's channel-padding residuals.
    types = tf.BuiltinOperator
    for i in range(graph.OperatorsLength()):
        op = graph.Operators(i)
        code = model.OperatorCodes(op.OpcodeIndex()).BuiltinCode()
        ids = op.InputsAsNumpy()
        result = op.Outputs(0)
        attrs = {}
        if code == types.DEQUANTIZE:
            weights[result] = buffer(ids[0], '<f2').astype('<f4')
            continue
        if code in (types.CONV_2D, types.DEPTHWISE_CONV_2D, types.MAX_POOL_2D):
            if code == types.MAX_POOL_2D:
                kind, opt = 'MaxPool', options(op, tf.Pool2DOptions)
                attrs['kernel_shape'] = [opt.FilterHeight(), opt.FilterWidth()]
            else:
                kind = 'Conv'
                depth = code == types.DEPTHWISE_CONV_2D
                opt = options(op, tf.DepthwiseConv2DOptions if depth else tf.Conv2DOptions)
                kernel = weights[ids[1]].transpose(3, 0, 1, 2) if depth else weights[ids[1]].transpose(0, 3, 1, 2)
                if depth:
                    attrs['group'] = kernel.shape[0]
                init(ids[1], kernel)
                init(ids[2], weights[ids[2]])
            if opt.FusedActivationFunction() != tf.ActivationFunctionType.NONE:
                raise ValueError('Unexpected fused activation')
            attrs.update(strides=[opt.StrideH(), opt.StrideW()],
                         auto_pad='SAME_UPPER' if opt.Padding() == tf.Padding.SAME else 'VALID')
        elif code == types.PRELU:
            kind = 'PRelu'
            init(ids[1], weights[ids[1]].reshape(-1, 1, 1))
        elif code == types.ADD:
            kind = 'Add'
        elif code == types.PAD:
            kind = 'Pad'
            pads = buffer(ids[1], '<i4')[[0, 3, 1, 2]].T.flatten().astype('<i8')
            init(ids[1], pads)
        else:
            raise ValueError('Unexpected operator')
        nodes.append(h.make_node(kind, list(map(name, ids)), [name(result)], **attrs))
    def tensor(index):
        shape = graph.Tensors(index).ShapeAsNumpy()[[0, 3, 1, 2]].tolist()
        return h.make_tensor_value_info(name(index), onnx.TensorProto.FLOAT, shape)
    network = h.make_graph(nodes, 'MediaPipe Face Mesh 468', [tensor(graph.Inputs(0))],
                           [tensor(i) for i in graph.OutputsAsNumpy()], constants)
    port = h.make_model(network, opset_imports=[h.make_opsetid('', 13)], ir_version=8)
    port.doc_string = 'Google MediaPipe / Apache-2.0. Converted from float16 TFLite to NCHW ONNX FP32.'
    onnx.checker.check_model(port)
    return port.SerializeToString(deterministic=True)


if __name__ == '__main__':
    DIR.mkdir(exist_ok=True, parents=True)
    for filename, (sha, size) in FINAL.items():
        dest = DIR / filename
        if not (dest.is_file() and dest.stat().st_size == size and
                hashlib.sha256(dest.read_bytes()).hexdigest() == sha):
            payload = convert(checked_download())
            if len(payload) != size or hashlib.sha256(payload).hexdigest() != sha:
                raise ValueError('Conversion Face Mesh non conforme.')
            part = dest.with_suffix('.onnx.part')
            part.write_bytes(payload)
            part.replace(dest)
        print('Face Mesh 468 vérifié', dest.name, size)
