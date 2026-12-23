"""Teaches the base model the job. Usage: train.py BASE_ONNX VOCAB MASSIVE OUT [steps] [layers] [checkpoint to go on from]"""
import json, math, random, sys, time
import numpy as np, torch, torch.nn.functional as F
import data, decode
from grammar import INTENTS
from model import Brain, load_base
from tok import Pieces

base, vocab, massive, out = sys.argv[1:5]
STEPS = int(sys.argv[5]) if len(sys.argv) > 5 else 4000
LAYERS = int(sys.argv[6]) if len(sys.argv) > 6 else 6
GO_ON = sys.argv[7] if len(sys.argv) > 7 else None
BUDGET, POOL = 4096, 4096
torch.manual_seed(4 if GO_ON else 1); random.seed(4 if GO_ON else 1)
torch.set_num_threads(4)
tok = Pieces(vocab)
rows = data.load_massive(massive)
data.load_words(vocab)


def batches():
    """Endless batches of about BUDGET pieces, sentences of like length together."""
    while True:
        pool = []
        while len(pool) < POOL:
            w, seg, tags, spans = data.sample()
            if not w: continue
            ids, first = tok.encode(w)
            if len(ids) > 112: continue
            pool.append((ids, first, seg, [data.TID[t] for t in tags], [(ix, data.IID[i]) for ix, i in spans if ix]))
        pool.sort(key=lambda p: len(p[0]))
        cut, cur = [], []
        for p in pool:
            if cur and len(p[0]) * (len(cur) + 1) > BUDGET: cut.append(cur); cur = []
            cur.append(p)
        random.shuffle(cut)
        yield from cut


def tensors(b):
    T, Wm = max(len(p[0]) for p in b), max(len(p[1]) for p in b)
    ids = np.zeros((len(b), T), np.int64); mask = np.zeros((len(b), T), np.int64); first = np.zeros((len(b), Wm), np.int64)
    seg = np.full((len(b), Wm), -100, np.int64); tag = np.full((len(b), Wm), -100, np.int64)
    sb, sw, sid, want = [], [], [], []
    for i, (a, f, s, t, sp) in enumerate(b):
        ids[i, :len(a)] = a; mask[i, :len(a)] = 1; first[i, :len(f)] = f; seg[i, :len(s)] = s; tag[i, :len(t)] = t
        for ix, it in sp:
            k = len(want); want.append(it)
            for j in ix: sb.append(i); sw.append(j); sid.append(k)
    return [torch.from_numpy(x) for x in (ids, mask, first, seg, tag)] + [torch.tensor(x) for x in (sb, sw, sid, want)]


def loss_of(m, b):
    ids, mask, first, seg, tag, sb, sw, sid, want = tensors(b)
    with torch.autocast("cpu", dtype=torch.bfloat16):
        s, g, it = m(ids, mask, first)
    s, g, it = s.float(), g.float(), it.float()
    n = torch.zeros(len(want)).index_add_(0, sid, torch.ones(len(sid)))
    step = torch.zeros(len(want), it.shape[2]).index_add_(0, sid, it[sb, sw]) / n[:, None]
    return F.cross_entropy(s.flatten(0, 1), seg.flatten(), ignore_index=-100), F.cross_entropy(g.flatten(0, 1), tag.flatten(), ignore_index=-100), F.cross_entropy(step, want)


def read(m, text):
    w = [x for x in (data.norm(r) for r in text.split()) if x]
    ids, first = tok.encode(w)
    with torch.no_grad(): s, g, it = m(torch.tensor([ids]), None, torch.tensor([first]))
    return decode.steps(w, s[0].float().numpy(), g[0].float().numpy(), it[0].float().numpy())


def exam(m, path, show=0):
    m.eval()
    rows_ = decode.read_exam(path)
    ok = ints = 0
    for u, want in rows_:
        got = read(m, u)
        a, b = [decode.canon(x) for x in got], [decode.canon(x) for x in want]
        ok += a == b; ints += [x[0] for x in a] == [x[0] for x in b]
        if a != b and show: print("  ", u, "\n      got ", decode.show(got), "\n      want", decode.show(want), flush=True)
    m.train()
    return ok / len(rows_), ints / len(rows_)


def human(m, limit=1200):
    """Sentences real people said that were never trained on."""
    m.eval(); ok = ints = n = 0
    r = random.Random(3); test = [x for x in rows if x["partition"] == "test"]; r.shuffle(test)
    for row in test:
        s = data.convert(row)
        if not s or n >= limit: continue
        n += 1
        w = [data.norm(a) for a, _ in s.words]
        want = []
        for (x, t) in s.words:
            if t[0] == "B": want.append((t[2:], [x]))
            elif t[0] == "I": want[-1][1].append(x)
        got = read(m, " ".join(w))
        good = len(got) == 1 and got[0][0] == s.intent
        ints += good
        ok += good and decode.canon(got[0]) == decode.canon((s.intent, [(a, " ".join(b)) for a, b in want]))
    m.train()
    return ok / n, ints / n


if __name__ == "__main__":
    m = load_base(Brain(len(INTENTS), len(data.TAGS), LAYERS), base)
    if GO_ON:
        c = torch.load(GO_ON)
        assert c["intents"] == INTENTS and c["tags"] == data.TAGS, "the checkpoint knows other intents"
        m.load_state_dict(c["model"])
    k = .6 if GO_ON else 1
    heads = [p for n, p in m.named_parameters() if n.split(".")[0] in ("seg", "slot", "mix", "intent")]
    body = [p for n, p in m.named_parameters() if n.split(".")[0] not in ("seg", "slot", "mix", "intent")]
    opt = torch.optim.AdamW([{"params": body, "lr": k * 1.2e-4}, {"params": heads, "lr": k * 1e-3}], weight_decay=.01)
    sched = torch.optim.lr_scheduler.LambdaLR(opt, lambda i: min(1, (i + 1) / 200) * (0.02 + 0.98 * 0.5 * (1 + math.cos(math.pi * min(1, i / STEPS)))))
    t0 = time.time(); run = np.zeros(3); m.train()
    for i, b in enumerate(batches()):
        if i >= STEPS: break
        ls = loss_of(m, b)
        sum(ls).backward()
        torch.nn.utils.clip_grad_norm_(m.parameters(), 1.0)
        opt.step(); sched.step(); opt.zero_grad(set_to_none=True)
        run += [float(x.detach()) for x in ls]
        if (i + 1) % 100 == 0:
            print(f"step {i + 1} seg {run[0] / 100:.4f} slot {run[1] / 100:.4f} intent {run[2] / 100:.4f}  {(time.time() - t0) / 60:.1f} min", flush=True); run[:] = 0
        if (i + 1) % 1000 == 0 or i + 1 == STEPS:
            a, c = exam(m, "eval.txt"); d, e = human(m, 400)
            print(f"   exam {a:.3f} (what to do {c:.3f})   real people {d:.3f} (what to do {e:.3f})", flush=True)
            torch.save({"model": m.state_dict(), "layers": LAYERS, "intents": INTENTS, "tags": data.TAGS}, out)
    print("exam misses:"); exam(m, "eval.txt", show=1)
