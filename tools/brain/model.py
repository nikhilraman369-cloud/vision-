"""The language model inside Jarvis: a small transformer that reads a whole sentence once and marks, for every word,
which step it belongs to (seg), what it names (slot) and what is being asked (intent).

It starts from all-MiniLM-L6-v2 (Apache-2.0), so it already knows English; train.py teaches it the job.
"""
import torch
import torch.nn as nn
import torch.nn.functional as F


class Layer(nn.Module):
    def __init__(self, h, heads, ff, drop):
        super().__init__()
        self.h, self.heads, self.drop = h, heads, drop
        self.q, self.k, self.v, self.o = (nn.Linear(h, h) for _ in range(4))
        self.n1 = nn.LayerNorm(h, eps=1e-12)
        self.f1, self.f2 = nn.Linear(h, ff), nn.Linear(ff, h)
        self.n2 = nn.LayerNorm(h, eps=1e-12)

    def forward(self, x, mask):
        b, t, _ = x.shape
        def split(y):
            return y.view(b, t, self.heads, self.h // self.heads).transpose(1, 2)
        q, k, v = split(self.q(x)), split(self.k(x)), split(self.v(x))
        p = self.drop if self.training else 0.0
        a = F.scaled_dot_product_attention(q, k, v, attn_mask=mask, dropout_p=p)
        a = self.o(a.transpose(1, 2).reshape(b, t, self.h))
        x = self.n1(x + F.dropout(a, self.drop, self.training))
        y = self.f2(F.gelu(self.f1(x)))
        return self.n2(x + F.dropout(y, self.drop, self.training))


class Brain(nn.Module):
    def __init__(self, intents, slots, layers=6, vocab=30522, h=384, heads=12, ff=1536, maxpos=128, drop=0.1):
        super().__init__()
        self.drop = drop
        self.word = nn.Embedding(vocab, h)
        self.pos = nn.Embedding(maxpos, h)
        self.norm = nn.LayerNorm(h, eps=1e-12)
        self.layers = nn.ModuleList(Layer(h, heads, ff, drop) for _ in range(layers))
        self.seg = nn.Linear(h, 3)
        self.slot = nn.Linear(h, slots)
        self.mix = nn.Linear(h, h)
        self.intent = nn.Linear(h, intents)

    def encode(self, ids, mask=None):
        x = self.word(ids) + self.pos.weight[: ids.shape[1]]
        x = F.dropout(self.norm(x), self.drop, self.training)
        m = None if mask is None else mask[:, None, None, :].bool()
        for l in self.layers:
            x = l(x, m)
        return x

    def heads(self, w):
        w = F.dropout(w, self.drop, self.training)
        return self.seg(w), self.slot(w), self.intent(torch.tanh(self.mix(w)))

    def forward(self, ids, mask, first):
        x = self.encode(ids, mask)
        return self.heads(x.gather(1, first[:, :, None].expand(-1, -1, x.shape[2])))


def load_base(model, path):
    """Copies the pretrained weights out of the base model's ONNX file."""
    import onnx
    from onnx import numpy_helper as nh
    g = onnx.load(path).graph
    t = {i.name: torch.tensor(nh.to_array(i)) for i in g.initializer}
    seen = sorted((n for n in t if n.startswith("onnx::MatMul_")), key=lambda n: int(n.rsplit("_", 1)[1]))
    with torch.no_grad():
        model.word.weight.copy_(t["embeddings.word_embeddings.weight"])
        # token type 0 is always added in the base model: fold it into the positions.
        model.pos.weight.copy_(t["embeddings.position_embeddings.weight"][: model.pos.num_embeddings] + t["embeddings.token_type_embeddings.weight"][0])
        model.norm.weight.copy_(t["embeddings.LayerNorm.weight"]); model.norm.bias.copy_(t["embeddings.LayerNorm.bias"])
        for i, l in enumerate(model.layers):
            p = f"encoder.layer.{i}."
            mats = seen[i * 6:i * 6 + 6]
            for lin, m, b in zip((l.q, l.k, l.v, l.o, l.f1, l.f2), mats, (
                    "attention.self.query", "attention.self.key", "attention.self.value", "attention.output.dense", "intermediate.dense", "output.dense")):
                lin.weight.copy_(t[m].T); lin.bias.copy_(t[p + b + ".bias"])
            l.n1.weight.copy_(t[p + "attention.output.LayerNorm.weight"]); l.n1.bias.copy_(t[p + "attention.output.LayerNorm.bias"])
            l.n2.weight.copy_(t[p + "output.LayerNorm.weight"]); l.n2.bias.copy_(t[p + "output.LayerNorm.bias"])
    return model
