"""Index explicitly selected public Hugging Face model repositories and prepare
bounded, reviewed RVC candidates using the existing real CPU export/test engine.
Metadata is not evidence that a file is usable, licensed, or matches VoiceChange.
No VoiceChange crawling, service calls, premium access or private model downloads.
"""
import argparse
import json
import pathlib
import re
import sys
import urllib.parse
import urllib.request

HERE = pathlib.Path(__file__).resolve().parent
REPO_RE = re.compile(r"[A-Za-z0-9._-]+/[A-Za-z0-9._-]+")
HEX40 = re.compile(r"[0-9a-f]{40}")
HEX64 = re.compile(r"[0-9a-f]{64}")
ID = re.compile(r"[a-z0-9][a-z0-9-]{2,63}")
MAX_ARCHIVE = 250_000_000
MAX_BATCH = 8

def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

def check(condition, message):
    if not condition:
        raise ValueError(message)

def model_info(repo):
    check(REPO_RE.fullmatch(repo), "Invalid repository name")
    url = "https://huggingface.co/api/models/" + urllib.parse.quote(repo, safe="/") + "?blobs=true"
    req = urllib.request.Request(url, headers={"User-Agent": "VoiceLab-private-research/1.0", "Accept": "application/json"})
    with urllib.request.urlopen(req, timeout=60) as response:
        check(urllib.parse.urlparse(response.geturl()).hostname == "huggingface.co", "Unexpected metadata host")
        raw = response.read(16 * 1024 * 1024 + 1)
    check(len(raw) <= 16 * 1024 * 1024, "Metadata exceeds limit")
    data = json.loads(raw)
    check(data.get("private") is not True and not data.get("gated"), "Non-public or gated repository")
    check(HEX40.fullmatch(data.get("sha", "")), "Missing immutable revision")
    return data

def extract(repo, data):
    card = data.get("cardData") or {}
    license_name = card.get("license")
    if not isinstance(license_name, str):
        license_name = None
    rows = []
    for item in data.get("siblings", []):
        name = item.get("rfilename")
        if not isinstance(name, str) or not name.lower().endswith((".zip", ".pth", ".onnx", ".index", ".safetensors")):
            continue
        lfs = item.get("lfs") or {}
        size = lfs.get("size", item.get("size"))
        sha = lfs.get("sha256")
        rows.append(dict(repo=repo, revision=data["sha"], filename=name,
                         bytes=size if isinstance(size, int) else None,
                         sha256=sha if isinstance(sha, str) and HEX64.fullmatch(sha) else None,
                         repository_license=license_name, status="METADATA_ONLY",
                         site_equivalence=False, redistribution_cleared=False))
    return rows

def pin(candidate, rows):
    check(ID.fullmatch(candidate["id"]), "Invalid candidate ID")
    check(candidate["category"] in {"Cartoons", "Games", "Anime", "Movies & TV", "Original voices", "Natural"}, "Unsupported category")
    check(isinstance(candidate["target"], (float, int)) and 50 <= candidate["target"] <= 600, "Invalid target pitch")
    check(candidate["evaluation_only"] is True, "Explicit evaluation-only selection required")
    check(candidate["filename"].lower().endswith(".zip"), "Exporter currently supports ZIP RVC source")
    check(all(part not in ("", ".", "..") for part in candidate["filename"].split("/")), "Invalid archive path")
    check(not any(c in candidate["title"] + candidate["filename"] for c in "\r\n"), "Invalid metadata")
    matches = [r for r in rows if r["repo"] == candidate["repo"] and r["filename"] == candidate["filename"]]
    check(len(matches) == 1, "Missing or ambiguous source archive")
    r = matches[0]
    check(r["repository_license"] == candidate["expected_repository_license"], "Source license missing or changed; review required")
    check(r["sha256"] and isinstance(r["bytes"], int) and 1_000_000 < r["bytes"] <= MAX_ARCHIVE, "Missing hash or unsupported archive size")
    return dict(id=candidate["id"], title=candidate["title"], category=candidate["category"],
                repo=r["repo"], revision=r["revision"], filename=r["filename"], sha256=r["sha256"],
                bytes=r["bytes"], license=r["repository_license"] + "; private evaluation, original rights review required",
                target=candidate["target"], reference_url=candidate["reference_url"],
                reference_variant_note=candidate["reference_variant_note"])

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("fixture", type=pathlib.Path)
    parser.add_argument("--inventory-only", action="store_true")
    args = parser.parse_args()
    manifest = json.loads((HERE / "batch-sources.json").read_text(encoding="utf-8"))
    candidates = manifest["evaluation_candidates"]
    check(0 < len(candidates) <= MAX_BATCH, "Bounded batch required")
    check(len({c["id"] for c in candidates}) == len(candidates), "Duplicate candidate IDs")
    out = pathlib.Path("batch-evidence")
    rows, sources, failures = [], [], []
    for repo in manifest["metadata_repositories"]:
        try:
            data = model_info(repo)
            entries = extract(repo, data)
            rows.extend(entries)
            sources.append(dict(repo=repo, revision=data["sha"], files=len(entries),
                                bytes_known=sum(r["bytes"] or 0 for r in entries)))
            print("PUBLIC METADATA", repo, len(entries), flush=True)
        except Exception as exc:
            failures.append(dict(repo=repo, error=str(exc)[:300]))
    hashes = {r["sha256"] for r in rows if r["sha256"]}
    report = dict(sources=sources, metadata_errors=failures, files=len(rows), unique_known_hashes=len(hashes),
                  status="METADATA_ONLY_NOT_INSTALLED", model_identity_verified=False, entries=rows)
    write(out / "public-inventory.json", report)
    print("INVENTORY", len(rows), "files;", len(hashes), "unique known file hashes", flush=True)
    pinned, blocked = [], []
    for c in candidates:
        try:
            pinned.append(pin(c, rows))
        except Exception as exc:
            blocked.append(dict(id=c["id"], status="BLOCKED", error=str(exc)[:300]))
    write(out / "pinned-candidates.json", dict(candidates=pinned, blocked=blocked,
          acoustic_equivalence=False, redistribution_cleared=False))
    if args.inventory_only:
        return
    check(args.fixture.is_file(), "Missing verified speech fixture")
    check(bool(pinned), "No candidate passed provenance checks")
    import export
    export.CANDIDATES = pinned
    sys.argv = [str(HERE / "export.py"), str(args.fixture)]
    export.main()
    check(not blocked, "Some candidates blocked; inspect reports")
    print("BATCH CPU TEST COMPLETE; NOT A SITE EQUIVALENCE OR ANDROID ACCEPTANCE", flush=True)

if __name__ == "__main__":
    main()
