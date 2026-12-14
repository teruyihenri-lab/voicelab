#!/usr/bin/env bash
set -euo pipefail
mkdir -p app/libs app/src/engine/jniLibs app/src/engine/assets/validation .runtime-aar
curl -fL --retry 3 --connect-timeout 30 https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.12.40/sherpa-onnx-static-link-onnxruntime-1.12.40.aar -o .runtime-aar/sherpa.aar
printf '%s  %s\n' f6c225258b8528ab7537ff92fbb452df4c68d31632c19f45c8ddb9b56eea238d .runtime-aar/sherpa.aar | sha256sum -c
ORT_URL=https://repo.maven.apache.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/1.27.0/onnxruntime-android-1.27.0.aar
curl -fL --retry 3 --connect-timeout 30 "$ORT_URL" -o .runtime-aar/ort.aar
curl -fL --retry 3 --connect-timeout 30 "$ORT_URL.sha1" -o .runtime-aar/ort.sha1
python - <<'PY'
from pathlib import Path
import hashlib, re, zipfile
p=Path('.runtime-aar/ort.aar')
expected=Path('.runtime-aar/ort.sha1').read_text().strip().split()[0].lower()
assert re.fullmatch('[a-f0-9]{40}',expected)
with p.open('rb') as f: assert hashlib.file_digest(f,'sha1').hexdigest()==expected
for src,dst in [('sherpa.aar','sherpa-onnx.aar'),('ort.aar','onnxruntime-android.aar')]:
    with zipfile.ZipFile(Path('.runtime-aar')/src) as z, zipfile.ZipFile(Path('app/libs')/dst,'w') as out:
        assert 'classes.jar' in z.namelist()
        for info in z.infolist():
            if info.filename.startswith('jni/') or info.filename.endswith('.so'):continue
            out.writestr(info,z.read(info))
    with zipfile.ZipFile(Path('app/libs')/dst) as z:
        assert z.testzip() is None and not any(n.endswith('.so') for n in z.namelist())
    print('Java wrappers preserved:',dst)
PY
# Original audited native binaries, not a new build or arbitrary downloaded executable code.
cp -a .runtime-input/jniLibs/. app/src/engine/jniLibs/
cp -a .runtime-input/assets/. app/src/engine/assets/
espeak-ng -v en-us -s 150 -w .runtime-aar/test.wav "This is an offline voice model test. The sound is clear."
ffmpeg -v error -y -i .runtime-aar/test.wav -ar 24000 -ac 1 -f s16le app/src/engine/assets/validation/rvc-test.pcm
test "$(stat -c %s app/src/engine/assets/validation/rvc-test.pcm)" -gt 96000
