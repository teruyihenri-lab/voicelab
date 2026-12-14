import hashlib,json,pathlib,re,subprocess,sys,tempfile,zipfile
from pathlib import Path

mode,apk_path,sdk,manifest_path,native_path=sys.argv[1:6]
assert mode in ("engine","shell")
apk=Path(apk_path);bt=Path(sdk)/"build-tools/35.0.0"
def cmd(*args):return subprocess.check_output([str(x) for x in args],stderr=subprocess.STDOUT,text=True)
def digest(path):
    with path.open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()
signature=cmd(bt/"apksigner","verify","--print-certs",apk)
cert=re.search(r"Signer #1 certificate SHA-256 digest: ([a-f0-9]+)",signature).group(1)
badging=cmd(bt/"aapt","dump","badging",apk);permissions=cmd(bt/"aapt","dump","permissions",apk)
assert "package: name='com.hanzi.voicelab.modular'" in badging and f"versionCode='{8 if mode=='engine' else 7}'" in badging
assert "android.permission.INTERNET" not in permissions and "targetSdkVersion:'35'" in badging
cmd(bt/"zipalign","-c","-P","16","4",apk)
expected={}
for row in Path(native_path).read_text().splitlines():
    sha,size,name=row.split("\t");expected[name]=(sha,int(size))
with zipfile.ZipFile(apk) as z,tempfile.TemporaryDirectory() as d:
    assert z.testzip() is None
    names=set(z.namelist())
    assert "classes.dex" in names and z.read("assets/components.sha256")==Path(manifest_path).read_bytes()
    assert len(z.read("assets/component-downloads.tsv").decode().splitlines())==7
    assert len(z.read("assets/voice-catalog.tsv").decode().splitlines())==18
    assert not any(n.startswith("assets/models/") or n.endswith(".onnx") for n in names)
    libs={n for n in names if n.startswith("lib/") and n.endswith(".so")}
    if mode=="engine":
        assert libs==set(expected),libs
        for name,(sha,size) in expected.items():
            data=z.read(name);assert len(data)==size and hashlib.sha256(data).hexdigest()==sha,name
            f=Path(d)/Path(name).name;f.write_bytes(data)
            align=[int(line.split()[-1],0) for line in cmd("readelf","-lW",f).splitlines() if line.strip().startswith("LOAD ")]
            assert align and min(align)>=16384,(name,align)
        assert "assets/validation/rvc-test.pcm" in names
    else:
        assert not libs and "assets/engine-download.tsv" in names and "assets/validation/rvc-test.pcm" not in names
        assert apk.stat().st_size<10*1024*1024
report={"status":"MODULAR_APK_STATIC_PASS","variant":mode,"application_id":"com.hanzi.voicelab.modular","version_code":8 if mode=="engine" else 7,"bytes":apk.stat().st_size,"sha256":digest(apk),"cert_sha256":cert,"embedded_models":0,"native_libraries":sorted(libs),"native_bytes_identical_to_v15":mode=="engine","internet_permission":False,"device_execution":"NOT_TESTED"}
Path("modular-audit").mkdir(exist_ok=True)
Path("modular-audit",mode+".json").write_text(json.dumps(report,indent=2)+"\n")
if mode=="shell":
    engine=json.loads(Path("modular-audit/engine.json").read_text())
    assert engine["cert_sha256"]==cert and engine["application_id"]==report["application_id"] and engine["version_code"]>report["version_code"]
    print("SAME SIGNER AND PACKAGE: engine is a higher-version Android update")
print(json.dumps(report,indent=2))
