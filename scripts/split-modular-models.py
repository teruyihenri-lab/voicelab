"""Separate exact audited V1.5 model payloads and native libraries; no re-encoding."""
import hashlib
import json
from pathlib import Path
import re
import sys
import zipfile

PIN="696b5d0c7c5beff559487e0b103b93565e7012629dc450c1ea49f79d9be93c00"
IDS=("kokoro","sq","pocket","contentvec","rmvpe","venom","coldmix")
LIBS=("libmp3lame.so","libonnxruntime.so","libonnxruntime4j_jni.so","libsherpa-onnx-jni.so","libvoicemix_lame.so")

def digest(path):
    with path.open("rb") as f: return hashlib.file_digest(f,"sha256").hexdigest()
def safe(path):
    return 0<len(path)<=512 and all(p and p not in (".","..") and not p.startswith(".") and not any(ord(c)<32 or ord(c)==127 or c in "\\:" for c in p) for p in path.split("/"))
def extract(z,name,out,size,sha=None):
    info=z.getinfo(name)
    assert not info.is_dir() and info.file_size==size
    out.parent.mkdir(parents=True,exist_ok=True)
    h=hashlib.sha256(); n=0
    with z.open(info) as src,out.open("xb") as dst:
        while b:=src.read(1024*1024):
            n+=len(b);assert n<=size;h.update(b);dst.write(b)
    assert n==size and (sha is None or h.hexdigest()==sha),name
    return h.hexdigest()

def split(apk,audit_path,out,pin=PIN):
    audit=json.loads(audit_path.read_text())
    assert audit["status"]=="APK_STATIC_PASS" and audit["signature_verified"] and not audit["internet_permission"]
    assert apk.stat().st_size==audit["bytes"] and digest(apk)==audit["sha256"]==pin
    meta=out/"metadata";meta.mkdir(parents=True,exist_ok=False)
    runtime=out/"runtime-input";runtime.mkdir()
    packages=out/"packages";packages.mkdir()
    manifest=[];native=[];counts={id:{"files":0,"bytes":0} for id in IDS}
    with zipfile.ZipFile(apk) as z:
        names=z.namelist();assert len(names)==len(set(names))
        rows=z.read("assets/models/manifest.sha256").decode("utf-8").splitlines()
        assert len(rows)==audit["model_files_verified"]==756
        seen=set()
        for row in rows:
            sha,size,path=row.split("\t");size=int(size)
            assert re.fullmatch(r"[a-f0-9]{64}",sha) and 0<=size<=1024**3 and safe(path) and path not in seen
            seen.add(path);folder,rel=path.split("/",1)
            if folder=="rvc":
                assert rel in ("contentvec.onnx","rmvpe.onnx","venom.onnx");folder=rel.removesuffix(".onnx")
            assert folder in IDS and safe(rel)
            extract(z,"assets/models/"+path,packages/folder/"payload"/rel,size,sha)
            manifest.append(f"{sha}\t{size}\t{folder}/{rel}")
            counts[folder]["files"]+=1;counts[folder]["bytes"]+=size
        assert {n.removeprefix("assets/models/") for n in names if n.startswith("assets/models/") and not n.endswith("/") and n!="assets/models/manifest.sha256"}==seen
        for id in IDS:
            assert counts[id]["files"]>0 and 0<counts[id]["bytes"]<=1024**3
            (packages/id/"component.id").write_text(id+"\n",encoding="utf-8")
        for lib in LIBS:
            n="lib/arm64-v8a/"+lib;size=z.getinfo(n).file_size
            sha=extract(z,n,runtime/"jniLibs/arm64-v8a"/lib,size)
            native.append(f"{sha}\t{size}\t{n}")
        assert {n for n in names if n.startswith("lib/") and n.endswith(".so")}=={"lib/arm64-v8a/"+n for n in LIBS}
        for n in names:
            if n.startswith("assets/notices/") and not n.endswith("/"):
                rel=n.removeprefix("assets/");assert safe(rel)
                extract(z,n,runtime/"assets"/rel,z.getinfo(n).file_size)
    (meta/"components.sha256").write_text("\n".join(sorted(manifest))+"\n",encoding="utf-8")
    (runtime/"native.sha256").write_text("\n".join(sorted(native))+"\n",encoding="utf-8")
    report={"status":"EXACT_SOURCE_BYTES_VERIFIED","source_apk_sha256":pin,"component_counts":counts,"model_files":len(manifest),"native_libraries":len(native),"model_quantization_changed":False,"device_execution":"NOT_TESTED"}
    (meta/"component-audit.json").write_text(json.dumps(report,indent=2)+"\n")
    print(json.dumps(report,indent=2))

if __name__=="__main__":
    split(Path(sys.argv[1]),Path(sys.argv[2]),Path(sys.argv[3]))
