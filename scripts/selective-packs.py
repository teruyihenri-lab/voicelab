"""Repackage already CPU-tested private-evaluation voice packs individually.
Never publish unreviewed sources to a public model host, or bundle all packs into the APK.
"""
import datetime
import hashlib
import json
import os
from pathlib import Path
import shutil
import sys
import zipfile

IDS = ("mr-krabs-community", "minecraft-villager-community", "french-narrator-community", "gary-the-snail-community")
MAX_MODEL = 512 * 1024 * 1024

def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()

def split(root, ids, output):
    rows = []
    audit = json.loads((root / "voice-pack-audit.json").read_text())
    for ident in ids:
        matches = [r for r in audit if r.get("status") == "REAL_RVC_CPU_SPEECH_PASS" and r.get("manifest", {}).get("id") == ident]
        if len(matches) != 1:
            raise ValueError(f"{ident}: no unique CPU-tested record")
        record = matches[0]
        manifest = record["manifest"]
        pack = root / (ident + ".zip")
        if digest(pack) != record["pack_sha256"]:
            raise ValueError(f"{ident}: source archive hash mismatch")
        dest = output / ident
        dest.mkdir(parents=True, exist_ok=False)
        with zipfile.ZipFile(pack) as z:
            names = z.namelist()
            if sorted(names) != ["voice.onnx", "voice.properties"]:
                raise ValueError(f"{ident}: unexpected archive contents")
            prop_info = z.getinfo("voice.properties")
            model_info = z.getinfo("voice.onnx")
            if not (0 < prop_info.file_size <= 16384 and 0 < model_info.file_size <= MAX_MODEL and model_info.file_size == manifest["model_bytes"]):
                raise ValueError(f"{ident}: invalid sizes")
            props = z.read(prop_info)
            fields = {}
            for line in props.decode("utf-8").splitlines():
                key, value = line.split("=", 1)
                if key in fields:
                    raise ValueError("Duplicate manifest field")
                fields[key] = value
            for key, value in manifest.items():
                if key not in fields or (key in ("model_bytes", "sample_rate", "speaker_id") and int(fields[key]) != value) or (key == "target_pitch_hz" and float(fields[key]) != value) or (key not in ("model_bytes", "sample_rate", "speaker_id", "target_pitch_hz") and fields[key] != str(value)):
                    raise ValueError(f"{ident}: {key} mismatch")
            if fields["id"] != ident or fields["schema"] != "hanzi-rvc-v2-f0-768-v1":
                raise ValueError(f"{ident}: invalid identity")
            (dest / "voice.properties").write_bytes(props)
            with z.open(model_info) as stream, (dest / "voice.onnx").open("wb") as target:
                shutil.copyfileobj(stream, target, 1024*1024)
        if digest(dest / "voice.onnx") != manifest["sha256"]:
            raise ValueError(f"{ident}: synthesizer hash mismatch")
        rows.append(manifest)
        print("VERIFIED INDIVIDUAL PACK", ident, manifest["model_bytes"], manifest["sha256"], flush=True)
    return rows

def catalogue():
    source = Path("split/catalogue-rows.json")
    rows = json.loads(source.read_text())
    if {r["id"] for r in rows} != set(IDS) or len(rows) != len(IDS):
        raise ValueError("Unexpected catalog identities")
    server = os.environ["GITHUB_SERVER_URL"]
    repo = os.environ["GITHUB_REPOSITORY"]
    run = os.environ["GITHUB_RUN_ID"]
    artifacts = dict(zip(IDS, sys.argv[2:], strict=True))
    expiry = (datetime.datetime.now(datetime.timezone.utc) + datetime.timedelta(days=6)).strftime("%Y-%m-%dT%H:%M:%SZ")
    lines = ["HANZI_VOICE_CATALOG_V1"]
    for row in rows:
        artifact_id = artifacts[row["id"]]
        if not artifact_id.isdecimal() or int(artifact_id) <= 0:
            raise ValueError("Missing individual download artifact ID")
        link = f"{server}/{repo}/actions/runs/{run}/artifacts/{artifact_id}"
        cells = [row["id"], row["category"], row["title"], str(row["model_bytes"]), row["sha256"], link, expiry]
        if any("\n" in c or "\t" in c or "\r" in c for c in cells):
            raise ValueError("Invalid catalogue field")
        lines.append("\t".join(cells))
    Path("catalogue").mkdir(exist_ok=True)
    Path("catalogue/voice-catalog.tsv").write_text("\n".join(lines)+"\n", encoding="utf-8")
    print("CATALOGUE READY:", len(rows), "separate private download links; refreshable without APK reinstall")

if __name__ == "__main__":
    if sys.argv[1] == "split":
        out = Path("split")
        rows = split(Path(sys.argv[2]), IDS[:2], out) + split(Path(sys.argv[3]), IDS[2:], out)
        (out / "catalogue-rows.json").write_text(json.dumps(rows, indent=2)+"\n")
    elif sys.argv[1] == "catalogue":
        catalogue()
    else:
        raise SystemExit("Expected split or catalogue")
