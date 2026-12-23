"""BERT word pieces, written out so the app's Kotlin copy (Pieces.kt) can be checked against it word for word."""
import unicodedata


class Pieces:
    def __init__(self, path):
        self.v = {l.rstrip("\n"): i for i, l in enumerate(open(path, encoding="utf-8"))}
        self.unk, self.cls, self.sep = self.v["[UNK]"], self.v["[CLS]"], self.v["[SEP]"]
        self.cache = {}

    def word(self, w):
        """The pieces of one spoken word (already lower case, without edge punctuation)."""
        r = self.cache.get(w)
        if r is not None: return r
        t = "".join(c for c in unicodedata.normalize("NFD", w) if unicodedata.category(c) != "Mn")
        parts, cur = [], ""
        for c in t:
            o = ord(c)
            punct = 33 <= o <= 47 or 58 <= o <= 64 or 91 <= o <= 96 or 123 <= o <= 126 or unicodedata.category(c)[0] == "P"
            if punct:
                if cur: parts.append(cur); cur = ""
                parts.append(c)
            else: cur += c
        if cur: parts.append(cur)
        r = []
        for p in parts:
            i, out = 0, []
            while i < len(p):
                j = len(p)
                while j > i:
                    k = self.v.get(("##" if i else "") + p[i:j])
                    if k is not None: break
                    j -= 1
                if j == i: out = [self.unk]; break
                out.append(k); i = j
            r += out
        r = r or [self.unk]
        self.cache[w] = r
        return r

    def encode(self, words):
        """(piece ids with [CLS] and [SEP], where each word starts)"""
        ids, first = [self.cls], []
        for w in words:
            first.append(len(ids)); ids += self.word(w)
        return ids + [self.sep], first
