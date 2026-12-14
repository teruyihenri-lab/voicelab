#!/usr/bin/env python3
"""Keep the verified Sherpa AAR, but package only ARM64 and the Microsoft ORT runtime.
Do not use Gradle pickFirst: the selected native library must not depend on merge order.
"""
import pathlib, sys, zipfile
src, dst = map(pathlib.Path, sys.argv[1:3])
assert src.resolve() != dst.resolve()
removed=[]
with zipfile.ZipFile(src) as z, zipfile.ZipFile(dst, 'w') as out:
    names=z.namelist()
    assert 'classes.jar' in names and 'jni/arm64-v8a/libsherpa-onnx-jni.so' in names
    for info in z.infolist():
        n=info.filename
        if n.startswith('jni/') and (not n.startswith('jni/arm64-v8a/') or n.endswith('/libonnxruntime.so')):
            removed.append(n); continue
        out.writestr(info,z.read(info))
with zipfile.ZipFile(dst) as z:
    assert z.testzip() is None
    assert 'jni/arm64-v8a/libsherpa-onnx-jni.so' in z.namelist()
    assert not any(n.startswith('jni/') and n.endswith('/libonnxruntime.so') for n in z.namelist())
print('Filtered Sherpa AAR; removed',len(removed),'duplicate/non-ARM64 entries. Microsoft ORT supplies libonnxruntime.so.')
