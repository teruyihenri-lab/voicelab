import pathlib,sys,zipfile,hashlib,subprocess,tempfile,re,json
apk=pathlib.Path(sys.argv[1]); sdk=pathlib.Path(sys.argv[2]);tc=pathlib.Path(sys.argv[3]);bt=sdk/'build-tools'/'35.0.0'
def command(args): return subprocess.check_output([str(x) for x in args],stderr=subprocess.STDOUT,text=True)
assert apk.is_file(),apk
signature=command([bt/'apksigner','verify','--verbose',apk]); print(signature)
manifest=command([bt/'aapt','dump','badging',apk]);print(manifest[:3500]);assert "targetSdkVersion:'35'" in manifest and "package: name='com.hanzi.voicelab.character'" in manifest
permissions=command([bt/'aapt','dump','permissions',apk]);assert 'android.permission.INTERNET' not in permissions,permissions
command([bt/'zipalign','-c','-P','16','-v','4',apk])
with zipfile.ZipFile(apk) as z, tempfile.TemporaryDirectory() as tmp:
    assert z.testzip() is None
    names=set(z.namelist()); assert 'classes.dex' in names
    libs=sorted(n for n in names if n.startswith('lib/') and n.endswith('.so'))
    assert libs and all(n.startswith('lib/arm64-v8a/') for n in libs),libs
    for required in ['libvoicemix_lame.so','libmp3lame.so','libsherpa-onnx-jni.so','libonnxruntime.so','libonnxruntime4j_jni.so']: assert 'lib/arm64-v8a/'+required in names,required
    for n in libs:
        p=pathlib.Path(tmp)/pathlib.PurePosixPath(n).name;p.write_bytes(z.read(n));info=command([tc/'llvm-readelf','-lW',p]);align=[int(line.split()[-1],0) for line in info.splitlines() if line.strip().startswith('LOAD ')]
        assert align and min(align)>=16384,(n,align)
    rows=z.read('assets/models/manifest.sha256').decode().splitlines();assert len(rows)>20
    paths=set()
    for row in rows:
        sha,size,path=row.split('\t');p='assets/models/'+path;assert p in names and p not in paths;paths.add(p);assert z.getinfo(p).file_size==int(size)
        with z.open(p) as f: assert hashlib.file_digest(f,'sha256').hexdigest()==sha,p
    for p in ['kokoro/model.onnx','kokoro/voices.bin','kokoro/tokens.txt','sq/model.onnx','sq/tokens.txt','pocket/lm_flow.int8.onnx','pocket/lm_main.int8.onnx','pocket/encoder.onnx','pocket/decoder.int8.onnx','pocket/text_conditioner.onnx','pocket/vocab.json','pocket/token_scores.json','pocket/refs/A_intimate.wav','pocket/refs/B_authority.wav','pocket/refs/C_wide.wav','coldmix/01_cold_intimate.bin','coldmix/02_sub_impact.bin','coldmix/03_dark_authority.bin','coldmix/04_wide_cinematic.bin','coldmix/05_dark_outro.bin','rvc/contentvec.onnx','rvc/rmvpe.onnx','rvc/venom.onnx']: assert 'assets/models/'+p in paths,p
with apk.open('rb') as f: sha=hashlib.file_digest(f,'sha256').hexdigest()
report={'status':'APK_STATIC_PASS','apk':apk.name,'bytes':apk.stat().st_size,'sha256':sha,'native_libraries':libs,'model_files_verified':len(rows),'target_sdk':35,'abi':'arm64-v8a','internet_permission':False,'signature_verified':True,'elf_alignment_16k':True,'pocket_tts_embedded':True,'reference_mixer_tables':5,'reference_voices':3,'rvc_models_embedded':3,'device_execution':'NOT_TESTED'}
pathlib.Path('evidence').mkdir(exist_ok=True);pathlib.Path('evidence/apk-audit.json').write_text(json.dumps(report,indent=2)+'\n');print(json.dumps(report,indent=2))
