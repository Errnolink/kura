#!/usr/bin/env python3
"""Freeze dynamic symbolic dimensions in an ONNX vision model to fixed NCHW shapes.

Qualcomm Hexagon HTP (QNN EP) requires static input and intermediate tensor shapes
to compile the graph onto the NPU instead of falling back to CPU execution.
"""

from __future__ import annotations

import argparse
from pathlib import Path
import sys

import numpy as np
import onnx
import onnxruntime as ort
from onnxruntime.tools import onnx_model_utils


def freeze_shapes(src: Path, dst: Path, input_name: str, shape: list[int], verify: bool) -> None:
    model = onnx.load(str(src))
    for inp in model.graph.input:
        if inp.name != input_name:
            continue
        t_shape = inp.type.tensor_type.shape
        for dim_proto, fixed_val in zip(t_shape.dim, shape):
            if dim_proto.dim_param:
                onnx_model_utils.make_dim_param_fixed(model.graph, dim_proto.dim_param, fixed_val)
    onnx_model_utils.fix_output_shapes(model)
    onnx.save(model, str(dst))
    onnx.shape_inference.infer_shapes_path(str(dst), str(dst))

    if verify:
        x = np.random.default_rng(42).uniform(-1.0, 1.0, size=shape).astype(np.float32)
        s_src = ort.InferenceSession(str(src), providers=["CPUExecutionProvider"])
        s_dst = ort.InferenceSession(str(dst), providers=["CPUExecutionProvider"])
        out_src = s_src.run(None, {input_name: x})[-1]
        out_dst = s_dst.run(None, {input_name: x})[-1]
        diff = float(np.max(np.abs(out_src - out_dst)))
        n1 = out_src / (np.linalg.norm(out_src, axis=-1, keepdims=True) + 1e-12)
        n2 = out_dst / (np.linalg.norm(out_dst, axis=-1, keepdims=True) + 1e-12)
        cos = float(np.sum(n1 * n2))
        print(f"Verified {dst.name}: output shape={out_dst.shape}, max_abs_diff={diff:.2e}, cosine={cos:.6f}")
        if cos < 0.9999 or diff >= 5e-3:
            print("WARNING: Parity check failed", file=sys.stderr)
            sys.exit(2)


def main() -> None:
    parser = argparse.ArgumentParser(description="Freeze dynamic ONNX vision model shapes for QNN HTP.")
    parser.add_argument("input", type=Path, help="Input ONNX path")
    parser.add_argument("output", type=Path, help="Output static ONNX path")
    parser.add_argument("--input-name", default="pixel_values", help="Graph input tensor name")
    parser.add_argument("--shape", default="1,3,384,384", help="Comma-separated static NCHW shape")
    parser.add_argument("--no-verify", action="store_true", help="Skip ONNX Runtime parity check")
    args = parser.parse_args()

    shape = [int(x.strip()) for x in args.shape.split(",")]
    freeze_shapes(args.input, args.output, args.input_name, shape, verify=not args.no_verify)


if __name__ == "__main__":
    main()
