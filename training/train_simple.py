"""Train a Kura sorter head from a folder of labelled images.

Layout: one subfolder per class, for example
    data/wallpapers/*.jpg
    data/artworks/*.png
    data/memes/*.webp

Writes sorter_head.onnx, knn_seeds.bin and model_manifest.json to --out.
Copy those three files and the vision model to Pictures/Kura/models/ on the phone,
or import them in the app from Settings.
"""

from __future__ import annotations

import argparse
import json
import math
import struct
from pathlib import Path

import numpy as np
import onnx
import onnxruntime as ort
from onnx import TensorProto, helper
from PIL import Image
from scipy.optimize import minimize_scalar
from sklearn.linear_model import LogisticRegression
from sklearn.model_selection import StratifiedKFold

IMAGE_EXTS = {".jpg", ".jpeg", ".png", ".webp", ".bmp", ".gif"}
SIZE = 384
PRIVATE_KEY = "ecchi"


def load_pixels(path: Path) -> tuple[np.ndarray, int, int]:
    with Image.open(path) as im:
        im = im.convert("RGB")
        w, h = im.size
        arr = np.asarray(im.resize((SIZE, SIZE), Image.BILINEAR), dtype=np.float32)
    arr = arr / 127.5 - 1.0
    return arr.transpose(2, 0, 1)[None], w, h


def embedding_output(sess: ort.InferenceSession) -> str:
    for o in sess.get_outputs():
        if len(o.shape) == 2:
            return o.name
    return sess.get_outputs()[-1].name


def embed_all(files: list[Path], vision: str, providers: list[str], cache: Path) -> tuple[np.ndarray, np.ndarray]:
    done: dict[str, tuple[np.ndarray, int, int]] = {}
    if cache.exists():
        z = np.load(cache, allow_pickle=False)
        for p, e, w, h in zip(z["paths"], z["emb"], z["w"], z["h"]):
            done[str(p)] = (e, int(w), int(h))
    todo = [f for f in files if str(f) not in done]
    if todo:
        sess = ort.InferenceSession(vision, providers=providers)
        inp = sess.get_inputs()[0]
        out = embedding_output(sess)
        half = inp.type == "tensor(float16)"
        for i, f in enumerate(todo, 1):
            x, w, h = load_pixels(f)
            e = sess.run([out], {inp.name: x.astype(np.float16) if half else x})[0][0].astype(np.float32)
            done[str(f)] = (e / max(np.linalg.norm(e), 1e-12), w, h)
            if i % 25 == 0 or i == len(todo):
                print(f"embedded {i}/{len(todo)}", flush=True)
                keys = list(done)
                np.savez(cache, paths=np.array(keys), emb=np.stack([done[k][0] for k in keys]),
                         w=np.array([done[k][1] for k in keys]), h=np.array([done[k][2] for k in keys]))
    emb = np.stack([done[str(f)][0] for f in files])
    extra = np.array([aspect_res(done[str(f)][1], done[str(f)][2]) for f in files], dtype=np.float32)
    return emb, extra


def aspect_res(w: int, h: int) -> tuple[float, float]:
    aspect = min(4.0, max(0.2, w / max(1, h))) / 4.0
    res = min(1.0, math.log2(max(256, max(w, h))) / 14.0)
    return aspect, res


def softmax(z: np.ndarray) -> np.ndarray:
    z = z - z.max(axis=1, keepdims=True)
    e = np.exp(z)
    return e / e.sum(axis=1, keepdims=True)


def fit_temperature(X: np.ndarray, y: np.ndarray, C: float) -> float:
    folds = min(5, int(np.bincount(y).min()))
    if folds < 2:
        return 1.0
    oof = np.zeros((len(y), int(y.max()) + 1), dtype=np.float64)
    for tr, va in StratifiedKFold(folds, shuffle=True, random_state=0).split(X, y):
        m = LogisticRegression(C=C, class_weight="balanced", max_iter=3000).fit(X[tr], y[tr])
        oof[va] = m.decision_function(X[va])
    nll = lambda t: float(-np.mean(np.log(np.clip(softmax(oof / t)[np.arange(len(y)), y], 1e-7, 1))))
    return float(minimize_scalar(nll, bounds=(0.3, 6.0), method="bounded").x)


def export_head(model: LogisticRegression, temp: float, dim: int, path: Path) -> None:
    W = (model.coef_.T / temp).astype(np.float32)
    b = (model.intercept_ / temp).astype(np.float32)
    nodes = [
        helper.make_node("MatMul", ["input", "W"], ["mm"]),
        helper.make_node("Add", ["mm", "b"], ["logits"]),
        helper.make_node("Softmax", ["logits"], ["probs"], axis=-1),
    ]
    graph = helper.make_graph(
        nodes, "kura_head",
        [helper.make_tensor_value_info("input", TensorProto.FLOAT, [None, dim])],
        [helper.make_tensor_value_info("probs", TensorProto.FLOAT, [None, W.shape[1]]),
         helper.make_tensor_value_info("logits", TensorProto.FLOAT, [None, W.shape[1]])],
        [helper.make_tensor("W", TensorProto.FLOAT, W.shape, W.flatten()),
         helper.make_tensor("b", TensorProto.FLOAT, b.shape, b)],
    )
    m = helper.make_model(graph, opset_imports=[helper.make_opsetid("", 17)])
    m.ir_version = 9
    onnx.checker.check_model(m)
    onnx.save(m, path)


def export_seeds(emb: np.ndarray, y: np.ndarray, per_class: int, path: Path) -> int:
    rng = np.random.default_rng(0)
    picks = []
    for c in np.unique(y):
        idx = np.flatnonzero(y == c)
        picks += list(rng.choice(idx, min(per_class, len(idx)), replace=False))
    with open(path, "wb") as f:
        f.write(b"KURA" + struct.pack("<iii", 1, len(picks), emb.shape[1]))
        for i in picks:
            f.write(struct.pack("<B", int(y[i])) + emb[i].astype("<f2").tobytes())
    return len(picks)


def main() -> None:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--data", required=True, type=Path, help="folder with one subfolder per class")
    p.add_argument("--vision", required=True, help="SigLIP 2 SO400M-384 vision model (.onnx)")
    p.add_argument("--out", required=True, type=Path)
    p.add_argument("--review-classes", default="", help="comma-separated classes that always go to Needs Review")
    p.add_argument("--private-class", default="", help="folder whose images go to the locked Private collection; its probability alone can send an image to review")
    p.add_argument("--guard-threshold", type=float, default=0.22)
    p.add_argument("--seeds-per-class", type=int, default=150, help="0 to skip kNN seeds")
    p.add_argument("--C", type=float, default=5.0, help="logistic regression strength")
    p.add_argument("--cuda", action="store_true", help="use CUDAExecutionProvider for embedding")
    a = p.parse_args()

    classes = sorted(d.name for d in a.data.iterdir() if d.is_dir())
    if len(classes) < 2:
        raise SystemExit("need at least two class folders")
    files, y = [], []
    for ci, c in enumerate(classes):
        found = sorted(f for f in (a.data / c).rglob("*") if f.suffix.lower() in IMAGE_EXTS)
        files += found
        y += [ci] * len(found)
        print(f"{c}: {len(found)} images")
    y = np.array(y)
    a.out.mkdir(parents=True, exist_ok=True)

    providers = ["CUDAExecutionProvider", "CPUExecutionProvider"] if a.cuda else ["CPUExecutionProvider"]
    emb, extra = embed_all(files, a.vision, providers, a.out / "embeddings_cache.npz")
    X = np.concatenate([emb, extra], axis=1)

    temp = fit_temperature(X, y, a.C)
    model = LogisticRegression(C=a.C, class_weight="balanced", max_iter=3000).fit(X, y)
    acc = float((model.predict(X) == y).mean())
    export_head(model, temp, X.shape[1], a.out / "sorter_head.onnx")
    n_seeds = export_seeds(emb, y, a.seeds_per_class, a.out / "knn_seeds.bin") if a.seeds_per_class > 0 else 0

    review = [c for c in a.review_classes.split(",") if c]
    for c in review:
        if c not in classes:
            raise SystemExit(f"{c} is not one of the class folders: {classes}")
    if a.private_class:
        if a.private_class not in classes:
            raise SystemExit(f"{a.private_class} is not one of the class folders: {classes}")
        classes = [PRIVATE_KEY if c == a.private_class else c for c in classes]
        review = [PRIVATE_KEY if c == a.private_class else c for c in review]
    guard = PRIVATE_KEY if a.private_class else ""
    manifest = {
        "schema_version": 1,
        "name": "Kura head trained with train_simple.py",
        "vision_model": "vision_model.onnx",
        "head_model": "sorter_head.onnx",
        "knn_seeds": "knn_seeds.bin",
        "image_size": SIZE,
        "embedding_dim": int(emb.shape[1]),
        "append_aspect_and_res": True,
        "classes": classes,
        "review_classes": review,
        "default_conf_threshold": 0.45,
        "default_margin_threshold": 0.10,
        "guard_class": guard,
        "guard_threshold": a.guard_threshold,
        "backend": "cpu",
    }
    (a.out / "model_manifest.json").write_text(json.dumps(manifest, indent=2))
    print(f"classes {classes}; train accuracy {acc:.3f}; temperature {temp:.2f}; seeds {n_seeds}")
    print(f"wrote {a.out / 'sorter_head.onnx'}, knn_seeds.bin, model_manifest.json")


if __name__ == "__main__":
    main()
