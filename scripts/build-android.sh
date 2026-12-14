#!/usr/bin/env bash
# Build-time acquisition only. The installed app contains all models and code.
set -euo pipefail
cd "$(dirname "$0")/.."
ROOT="$PWD"
CACHE="$ROOT/.build-cache"
mkdir -p "$CACHE" app/libs app/src/main/jniLibs/arm64-v8a app/src/main/assets/models app/src/main/assets/notices
fetch() {
  local name="$1" hash="$2" url="$3" fallback="${4:-}"
  local p="$CACHE/$name"
  if ! printf '%s  %s\n' "$hash" "$p" | sha256sum -c --status; then
    rm -f "$p.part"
    if ! curl --fail --location --retry 3 --connect-timeout 30 -o "$p.part" "$url"; then
      [[ -n "$fallback" ]] || return 1
      curl --fail --location --retry 3 --connect-timeout 30 -o "$p.part" "$fallback"
    fi
    printf '%s  %s\n' "$hash" "$p.part" | sha256sum -c
    mv "$p.part" "$p"
  fi
  printf '%s  %s\n' "$hash" "$p" | sha256sum -c
}
BASE=https://github.com/k2-fsa/sherpa-onnx/releases/download
fetch sherpa-onnx.aar f6c225258b8528ab7537ff92fbb452df4c68d31632c19f45c8ddb9b56eea238d "$BASE/v1.12.40/sherpa-onnx-static-link-onnxruntime-1.12.40.aar"
fetch kokoro.tar.bz2 60703707bc05ccd48d60e1eb723f38b07d6e474795a0b6a588d7220400e0f7a4 "$BASE/tts-models/kokoro-multi-lang-v1_0.tar.bz2"
fetch sq.tar.bz2 2d7a3b3647a499ad40a28662edd5ff50eb8594ad7ace94a5d3525e280212bf99 "$BASE/tts-models/vits-piper-sq_AL-edon-medium.tar.bz2"
fetch pocket.tar.bz2 f4da7c7bd465f7b91e89191487fe90504396a51d6f0bcf94d0787633e2657293 "$BASE/tts-models/sherpa-onnx-pocket-tts-int8-2026-01-26.tar.bz2"
fetch lame-3.100.tar.gz ddfe36cab873794038ae2c1210557ad34857a4b6bdc515785d1da9e175b1da1e https://deb.debian.org/debian/pool/main/l/lame/lame_3.100.orig.tar.gz https://downloads.sourceforge.net/project/lame/lame/3.100/lame-3.100.tar.gz
# Pinned RVC networks. The synthesizer is the verified output of the separate research export.
fetch contentvec.onnx 4b31ed3d95a568fab7952de923ff7f7d3d17128ea6fce69f665509d24c3156db https://huggingface.co/wok000/weights_gpl/resolve/d1b578cfcdf944dd3910786f7604754c79234b36/content-vec/contentvec-f.onnx
fetch rmvpe.onnx 84f0586308e36157f75b77c8591bf636d6719c0c4ba95f8faf3df479e7566219 https://huggingface.co/wok000/weights_gpl/resolve/d1b578cfcdf944dd3910786f7604754c79234b36/rmvpe/rmvpe_20231006.onnx
printf '%s  %s\n' 7a2aa80b300bb11aeeb89e61098a8e62ab43a8feec8da5032627152841f22d17 "$ROOT/.rvc-prepared/venom.onnx" | sha256sum -c
mkdir -p app/src/main/assets/models/rvc
cp "$CACHE/contentvec.onnx" "$CACHE/rmvpe.onnx" "$ROOT/.rvc-prepared/venom.onnx" app/src/main/assets/models/rvc/
cp evidence/venom-provenance.json app/src/main/assets/notices/
cp docs/licenses/RVC_EXPORTER_LICENSE.txt app/src/main/assets/notices/
python3 scripts/repack-sherpa-aar.py "$CACHE/sherpa-onnx.aar" app/libs/sherpa-onnx.aar
# Build-host numerical tables, not a Python runtime on the phone.
python3 -m pip install --disable-pip-version-check --only-binary=:all: numpy==2.3.5 scipy==1.17.0
python3 scripts/generate-reference-data.py
python3 - "$CACHE" <<'PY'
import sys, tarfile, pathlib, shutil, hashlib, zipfile
cache=pathlib.Path(sys.argv[1]); dest=pathlib.Path('app/src/main/assets/models'); notices=pathlib.Path('app/src/main/assets/notices')
for slug,filename in [('kokoro','kokoro.tar.bz2'),('sq','sq.tar.bz2')]:
    staging=cache/(slug+'-extract'); shutil.rmtree(staging,ignore_errors=True); staging.mkdir()
    with tarfile.open(cache/filename) as t:
        for m in t.getmembers():
            p=pathlib.PurePosixPath(m.name)
            if p.is_absolute() or '..' in p.parts or not (m.isfile() or m.isdir()): raise RuntimeError('Unsafe archive member: '+m.name)
        t.extractall(staging,filter='data')
    candidates=[p for p in staging.rglob('*.onnx') if p.is_file()]
    if slug=='kokoro': candidates=[p for p in candidates if p.name=='model.onnx']
    else: candidates=[p for p in candidates if p.name=='model.onnx' or 'edon' in p.name]
    assert len(candidates)==1,[(p.name,p.stat().st_size) for p in candidates]
    source=candidates[0].parent; target=dest/slug; shutil.rmtree(target,ignore_errors=True); shutil.copytree(source,target)
    if candidates[0].name!='model.onnx': (target/candidates[0].name).rename(target/'model.onnx')
    assert (target/'tokens.txt').is_file() and (target/'espeak-ng-data').is_dir(), f'{slug} missing phonemizer data'
    if slug=='kokoro':
        for name in ['voices.bin','lexicon-us-en.txt','lexicon-zh.txt']: assert (target/name).is_file(),name
    for p in target.iterdir():
        if p.is_file() and ('license' in p.name.lower() or 'card' in p.name.lower() or 'copying' in p.name.lower() or p.name.lower()=='readme.md'):
            shutil.copyfile(p,notices/(slug+'-'+p.name))
    print(slug, 'model bytes', (target/'model.onnx').stat().st_size)
# Pocket TTS model archive: keep all five networks, vocabulary and notices; omit upstream demo WAVs.
staging=cache/'pocket-extract';shutil.rmtree(staging,ignore_errors=True);staging.mkdir()
with tarfile.open(cache/'pocket.tar.bz2') as t:
    for m in t.getmembers():
        q=pathlib.PurePosixPath(m.name)
        if q.is_absolute() or '..' in q.parts or not (m.isfile() or m.isdir()):raise RuntimeError('Unsafe archive member: '+m.name)
    t.extractall(staging,filter='data')
source=next(staging.rglob('lm_main.int8.onnx')).parent
target=dest/'pocket';shutil.rmtree(target,ignore_errors=True);target.mkdir()
for name in ['lm_flow.int8.onnx','lm_main.int8.onnx','encoder.onnx','decoder.int8.onnx','text_conditioner.onnx','vocab.json','token_scores.json','LICENSE','README.md']:
    shutil.copyfile(source/name,target/name)
for name in ['LICENSE','README.md']:shutil.copyfile(source/name,notices/('pocket-'+name))
refs=target/'refs';refs.mkdir()
ref_hashes={'A_intimate.wav':'566b2a6e644373f3c73ea61a74eb2c98186e4c4c154b4fd6648274c09a44fb9f','B_authority.wav':'6ae15fea35a56136fd2dd91b761181d4a6dda5d9a33533b7a790550024b1040a','C_wide.wav':'07353551b68e3ec37d033ebc03352d4d042f7b31c367f576fd1f709fa00cc41f'}
import wave
for name,digest in ref_hashes.items():
    p=pathlib.Path('private_voice_refs')/name
    assert hashlib.sha256(p.read_bytes()).hexdigest()==digest,name
    with wave.open(str(p),'rb') as w:assert (w.getframerate(),w.getnchannels(),w.getsampwidth())==(24000,1,2)
    shutil.copyfile(p,refs/name)
# Only the verified copies inside models/pocket are packaged.
print('Pocket TTS files',len(list(target.glob('*.onnx'))),'reference voices',len(ref_hashes))
rows=[]
for p in sorted(dest.rglob('*')):
    if p.is_file() and p.name!='manifest.sha256':
        with p.open('rb') as f: h=hashlib.file_digest(f,'sha256').hexdigest()
        rows.append(f'{h}\t{p.stat().st_size}\t{p.relative_to(dest).as_posix()}')
(dest/'manifest.sha256').write_text('\n'.join(rows)+'\n')
print('Model files hashed:',len(rows))
with zipfile.ZipFile(cache/'sherpa-onnx.aar') as z:
    assert 'classes.jar' in z.namelist()
    assert any(n.startswith('jni/arm64-v8a/') and n.endswith('libsherpa-onnx-jni.so') for n in z.namelist())
    for n in z.namelist():
        if n.startswith('META-INF/') and any(w in n.lower() for w in ['license','notice']):
            (notices/('sherpa-'+pathlib.PurePosixPath(n).name)).write_bytes(z.read(n))
PY
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
[[ -n "$SDK" ]] || { echo 'ANDROID_SDK_ROOT is missing' >&2; exit 1; }
NDK="$SDK/ndk/28.1.13356709"
TC="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
[[ -x "$TC/aarch64-linux-android29-clang" ]] || { echo "Missing NDK $NDK" >&2; exit 1; }
LAME_SRC="$CACHE/lame-3.100"
rm -rf "$LAME_SRC"
tar -xzf "$CACHE/lame-3.100.tar.gz" -C "$CACHE"
(cd "$LAME_SRC" && CC="$TC/aarch64-linux-android29-clang" AR="$TC/llvm-ar" RANLIB="$TC/llvm-ranlib" STRIP="$TC/llvm-strip" CFLAGS='-O2 -fPIC' ./configure --host=aarch64-linux-android --disable-frontend --disable-decoder --disable-gtktest --disable-shared --enable-static --with-pic && make -j2)
OUT="$ROOT/app/src/main/jniLibs/arm64-v8a"
"$TC/aarch64-linux-android29-clang" -shared -Wl,-soname,libmp3lame.so -Wl,-z,max-page-size=16384 -Wl,--whole-archive "$LAME_SRC/libmp3lame/.libs/libmp3lame.a" -Wl,--no-whole-archive -lm -o "$OUT/libmp3lame.so"
mkdir -p "$CACHE/include/lame"; cp "$LAME_SRC/include/lame.h" "$CACHE/include/lame/lame.h"
"$TC/aarch64-linux-android29-clang" -shared -fPIC -O2 -I"$CACHE/include" -L"$OUT" -Wl,-z,max-page-size=16384 -Wl,-z,defs "$ROOT/native/lame_bridge.c" -lmp3lame -o "$OUT/libvoicemix_lame.so"
cp "$LAME_SRC/COPYING" app/src/main/assets/notices/LAME-COPYING.txt
cp "$CACHE/lame-3.100.tar.gz" app/src/main/assets/notices/LAME-3.100-source.tar.gz
cp docs/THIRD_PARTY.md app/src/main/assets/notices/THIRD_PARTY.md
cp docs/licenses/SONIC-LICENSE.txt app/src/main/assets/notices/SONIC-LICENSE.txt
"$TC/llvm-readelf" -d "$OUT/libvoicemix_lame.so"
# Avoid accidental network-dependent or model-free builds.
gradle --no-daemon :core:test :app:assembleDebug
python3 scripts/audit-apk.py app/build/outputs/apk/debug/app-debug.apk "$SDK" "$TC"
