"""Turns a trained brain into the files the app ships. Usage: export.py CHECKPOINT VOCAB OUT_DIR
Writes brain.onnx (8-bit weights), vocab.txt and labels.txt."""
import os, shutil, sys, time
import numpy as np, onnx, torch
from onnxruntime.quantization import QuantType, quantize_dynamic
from onnxruntime.quantization.shape_inference import quant_pre_process
from grammar import NEED
from model import Brain

ck, vocab, out = sys.argv[1:4]
os.makedirs(out, exist_ok=True)
c = torch.load(ck, map_location="cpu", weights_only=False)
m = Brain(len(c["intents"]), len(c["tags"]), c["layers"]); m.load_state_dict(c["model"]); m.eval()


class One(torch.nn.Module):
    """One sentence in, three score tables out."""
    def __init__(self, m): super().__init__(); self.m = m
    def forward(self, ids, first): return self.m(ids, None, first)


raw = os.path.join(out, "float.onnx")
torch.onnx.export(One(m), (torch.ones(1, 12, dtype=torch.long), torch.ones(1, 9, dtype=torch.long)), raw, input_names=["ids", "first"], output_names=["seg", "slot", "intent"],
                  dynamic_axes={"ids": {1: "t"}, "first": {1: "w"}, "seg": {1: "w"}, "slot": {1: "w"}, "intent": {1: "w"}}, opset_version=17, dynamo=False)
pre = os.path.join(out, "pre.onnx")
quant_pre_process(raw, pre, skip_symbolic_shape=True)
final = os.path.join(out, "brain.onnx")
quantize_dynamic(pre, final, weight_type=QuantType.QInt8, per_channel=True, reduce_range=False, op_types_to_quantize=["MatMul", "Gather", "Gemm"], extra_options={"MatMulConstBOnly": True})
os.remove(raw); os.remove(pre)
shutil.copy(vocab, os.path.join(out, "vocab.txt"))
with open(os.path.join(out, "labels.txt"), "w") as f:
    f.write(" ".join(c["intents"]) + "\n" + " ".join(c["tags"]) + "\n" + " ".join(f"{k}:{v[0]}" for k, v in NEED.items() if len(v) == 1) + "\n")
print("brain.onnx %.1f MB" % (os.path.getsize(final) / 1e6), "inputs", [i.name for i in onnx.load(final).graph.input])
