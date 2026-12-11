#!/usr/bin/env python3
"""Find free, phone-ready LLMs (MediaPipe .task files, no login needed) and write brain_models.json.

Runs on the GitHub build server (the phone app downloads the list from the release), so every link
the app offers was checked the same day: the repo isn't gated and the file really downloads.
"""
import json, re, sys, urllib.request

API = "https://huggingface.co/api/models"
# Candidates, smallest first. Gated repos (e.g. Gemma) are skipped automatically: they need a login.
REPOS = [
    "litert-community/Qwen2.5-0.5B-Instruct",
    "litert-community/Qwen3-0.6B",
    "litert-community/gemma-3-270m-it",
    "litert-community/Gemma3-1B-IT",
    "litert-community/Qwen2.5-1.5B-Instruct",
    "litert-community/Qwen3-1.7B",
    "litert-community/DeepSeek-R1-Distill-Qwen-1.5B",
    "litert-community/Qwen2.5-3B-Instruct",
    "litert-community/Phi-4-mini-instruct",
    "litert-community/Qwen3-4B",
]
CHIP = re.compile(r"(?:mt\d{4}|sm\d{4}|qualcomm|tpu|npu|web|_gpu|\.web)", re.I)
MAX_BYTES = 4_500_000_000


def get(url):
    req = urllib.request.Request(url, headers={"User-Agent": "nexus-build"})
    with urllib.request.urlopen(req, timeout=30) as r:
        return json.load(r)


def downloads(url):
    """True if the file downloads without a login (follows redirects, reads 1 byte)."""
    req = urllib.request.Request(url, headers={"User-Agent": "nexus-build", "Range": "bytes=0-0"})
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            return r.status in (200, 206)
    except Exception as e:
        print("  not downloadable:", e, file=sys.stderr)
        return False


def template(repo):
    r = repo.lower()
    if "gemma" in r: return "gemma"
    if "phi" in r: return "phi"
    return "chatml"


def pick(files):
    tasks = [f for f in files if f["path"].endswith(".task") and not CHIP.search(f["path"]) and 1_000_000 < f.get("size", 0) <= MAX_BYTES]
    if not tasks: return None
    q8 = [f for f in tasks if re.search(r"q8|int8", f["path"], re.I)]
    pool = q8 or tasks
    # Shortest context variant is the fastest to load and run.
    return min(pool, key=lambda f: (f.get("size", 0)))


out = []
for repo in REPOS:
    try:
        info = get(f"{API}/{repo}")
    except Exception as e:
        print(f"{repo}: not found ({e})", file=sys.stderr); continue
    if info.get("gated"):
        print(f"{repo}: gated (needs a login), skipped", file=sys.stderr); continue
    try:
        files = get(f"{API}/{repo}/tree/main")
    except Exception as e:
        print(f"{repo}: no file list ({e})", file=sys.stderr); continue
    f = pick(files)
    if not f:
        print(f"{repo}: no phone .task file", file=sys.stderr); continue
    url = f"https://huggingface.co/{repo}/resolve/main/{f['path']}?download=true"
    if not downloads(url): continue
    name = repo.split("/")[1]
    out.append({"id": name.lower(), "title": name, "repo": repo, "file": f["path"], "bytes": f["size"], "url": url, "template": template(repo)})
    print(f"{repo}: {f['path']} ({f['size'] / 1e9:.2f} GB) ✓", file=sys.stderr)

out.sort(key=lambda m: m["bytes"])
json.dump({"models": out}, open("brain_models.json", "w"), indent=1)
print(f"{len(out)} models", file=sys.stderr)
