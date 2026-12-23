"""Scores the exported 8-bit brain exactly as the app runs it. Usage: check.py DIR EXAM... [--misses]"""
import sys, time
import numpy as np, onnxruntime as ort
import data, decode
from tok import Pieces

d = sys.argv[1]; exams = [a for a in sys.argv[2:] if not a.startswith("--")]
tok = Pieces(d + "/vocab.txt")
o = ort.SessionOptions(); o.intra_op_num_threads = 1
s = ort.InferenceSession(d + "/brain.onnx", o)
ms = []


def read(text):
    w = [x for x in (data.norm(r) for r in text.split()) if x]
    ids, first = tok.encode(w)
    t = time.perf_counter()
    a, b, c = s.run(None, {"ids": np.array([ids], np.int64), "first": np.array([first], np.int64)})
    ms.append((time.perf_counter() - t) * 1000)
    return decode.steps(w, a[0], b[0], c[0])


for e in exams:
    ok = what = 0; rows = decode.read_exam(e)
    for u, want in rows:
        got = read(u)
        a, b = [decode.canon(x) for x in got], [decode.canon(x) for x in want]
        ok += a == b; what += [x[0] for x in a] == [x[0] for x in b]
        if a != b and "--misses" in sys.argv: print("  ", u, "\n      got ", decode.show(got), "\n      want", decode.show(want))
    print(f"{e}: all right {ok}/{len(rows)} = {ok / len(rows):.3f}, what to do {what / len(rows):.3f}")
print(f"one reading: {np.median(ms):.2f} ms (slowest {max(ms):.1f} ms) on one core here")
