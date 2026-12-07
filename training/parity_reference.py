import sys
import time
from pathlib import Path

import numpy as np
import onnxruntime as ort


def main() -> None:
    dump, model = Path(sys.argv[1]), sys.argv[2]
    sess = ort.InferenceSession(model, providers=["CPUExecutionProvider"])
    inp = sess.get_inputs()[0]
    ids = sorted(int(p.stem) for p in dump.glob("*.in"))[: int(sys.argv[3]) if len(sys.argv) > 3 else None]
    backends = sorted({p.suffix[1:] for p in dump.iterdir() if p.suffix not in (".in", ".meta")})
    cos = {b: [] for b in backends}
    for i in ids:
        x = np.fromfile(dump / f"{i}.in", dtype="<f4").reshape(1, 3, 384, 384)
        if inp.type == "tensor(float16)":
            x = x.astype(np.float16)
        t0 = time.time()
        out = sess.run(None, {inp.name: x})[-1][0].astype(np.float64)
        ref = out / np.linalg.norm(out)
        row = []
        for b in backends:
            f = dump / f"{i}.{b}"
            if f.exists():
                e = np.fromfile(f, dtype="<f4").astype(np.float64)
                cos[b].append(float(ref @ e / np.linalg.norm(e)))
                row.append(f"{b}={cos[b][-1]:.5f}")
        print(f"{i}: {' '.join(row)} ({time.time() - t0:.0f}s)", flush=True)
    print(f"reference: {Path(model).name} on PC CPU, {len(ids)} tensors, input {inp.type}")
    for b, v in cos.items():
        a = np.array(v)
        print(f"{b}: n={len(a)} cosine mean {a.mean():.5f} min {a.min():.5f} p10 {np.percentile(a, 10):.5f}")


if __name__ == "__main__":
    main()
