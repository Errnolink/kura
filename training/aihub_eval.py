import argparse
import json
import time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import numpy as np
import qai_hub as hub

VARIANTS = {
    "npu_fp16": ("fp32", "--target_runtime precompiled_qnn_onnx --compute_unit npu --quantize_full_type float16"),
    "gpu_fp32": ("fp32", "--target_runtime onnx --compute_unit gpu"),
    "cpu_fp32": ("fp32", "--target_runtime onnx --compute_unit cpu"),
    "cpu_int8": ("int8", "--target_runtime onnx --compute_unit cpu"),
}
DEVICE: hub.Device
INPUTS: np.ndarray
REF: np.ndarray


def log(msg: str) -> None:
    print(f"{time.strftime('%H:%M:%S')} {msg}", flush=True)


def cosine(out: np.ndarray) -> dict:
    out = out.reshape(len(REF), -1).astype(np.float64)
    c = (out * REF).sum(1) / (np.linalg.norm(out, axis=1) * np.linalg.norm(REF, axis=1))
    return {"mean": round(float(c.mean()), 5), "min": round(float(c.min()), 5)}


def run(name: str, uploaded: dict) -> dict:
    src, options = VARIANTS[name]
    res: dict = {"variant": name, "options": options}
    try:
        log(f"{name}: compile")
        cj = hub.submit_compile_job(model=uploaded[src], device=DEVICE, options=options, name=f"kura-{name}", input_specs={"pixel_values": ((1, 3, 384, 384), "float32")})
        res["compile_job"] = cj.job_id
        target = cj.get_target_model()
        if target is None:
            res["error"] = f"compile failed: {cj.get_status().message}"
            return res
        log(f"{name}: profile + inference")
        pj = hub.submit_profile_job(model=target, device=DEVICE, name=f"kura-{name}-profile")
        ij = hub.submit_inference_job(model=target, device=DEVICE, inputs={"pixel_values": [x[None] for x in INPUTS]}, name=f"kura-{name}-infer")
        res["profile_job"], res["inference_job"] = pj.job_id, ij.job_id
        prof = pj.download_profile()
        summary = prof.get("execution_summary", {})
        res["ms"] = round(summary.get("estimated_inference_time", 0) / 1000, 1)
        res["peak_mb"] = round(summary.get("estimated_inference_peak_memory", 0) / 1e6, 1)
        outs = ij.download_output_data()
        if outs is None:
            res["error"] = f"inference failed: {ij.get_status().message}"
            return res
        key = "pooler_output" if "pooler_output" in outs else sorted(outs)[-1]
        res["cosine"] = cosine(np.concatenate([np.asarray(o) for o in outs[key]]))
        log(f"{name}: {res['ms']} ms, cosine {res['cosine']}")
    except Exception as e:
        res["error"] = repr(e)
        log(f"{name}: ERROR {e!r}")
    return res


def main() -> None:
    global DEVICE, INPUTS, REF
    p = argparse.ArgumentParser(description="Compile, profile and score Kura's vision model on Qualcomm AI Hub.")
    p.add_argument("--fp32", required=True, help="FP32 vision model (.onnx file or folder with external data)")
    p.add_argument("--int8", help="INT8 vision model, needed for cpu_int8")
    p.add_argument("--inputs", required=True, help=".npy of preprocessed pixel_values, shape [N,3,384,384]")
    p.add_argument("--ref", required=True, help=".npy of FP32 reference pooler_output, shape [N,1152]")
    p.add_argument("--device", default="Samsung Galaxy S24 (Family)")
    p.add_argument("--out", default="aihub_results.json")
    p.add_argument("variants", nargs="*", default=list(VARIANTS))
    a = p.parse_args()
    DEVICE = hub.Device(a.device)
    INPUTS = np.load(a.inputs).astype(np.float32)
    REF = np.load(a.ref).astype(np.float64)
    models = {"fp32": a.fp32, "int8": a.int8}
    names = a.variants
    needed = {VARIANTS[n][0] for n in names}
    uploaded = {}
    for key in needed:
        log(f"upload {key}")
        uploaded[key] = hub.upload_model(models[key])
    with ThreadPoolExecutor(len(names)) as pool:
        results = list(pool.map(lambda n: run(n, uploaded), names))
    Path(a.out).write_text(json.dumps(results, indent=2))
    for r in results:
        log(json.dumps(r))


if __name__ == "__main__":
    main()
