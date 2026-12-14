#!/usr/bin/env python3
"""Compare Kotlin output against the original Python recipe on identical float inputs.
Host-only: Python 3.13, numpy 2.3.5, scipy 1.17.0, soundfile, Java and kotlinc.
Optional input dir permits reuse of locally generated dry narration (no speech model needed
for the mathematical comparison). Without it, deterministic synthetic test signals are used.
"""
import argparse, hashlib, json, pathlib, subprocess, sys, tempfile
import numpy as np
import scipy
from scipy.signal import resample_poly, welch
ROOT=pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/'docs/original_cold_mix'))
from mix_voice import mix
p=argparse.ArgumentParser();p.add_argument('--input-dir',type=pathlib.Path);p.add_argument('--output-dir',type=pathlib.Path,required=True);p.add_argument('--tables',type=pathlib.Path);p.add_argument('--existing-output',type=pathlib.Path);a=p.parse_args()
a.output_dir.mkdir(parents=True,exist_ok=True)
profiles=json.loads((ROOT/'docs/original_cold_mix/cold_mix_presets.json').read_text());sr=44100
src=a.input_dir or a.output_dir/'input';src.mkdir(parents=True,exist_ok=True)
if not a.input_dir:
    for i,key in enumerate(profiles):
        n=sr*(4+i);t=np.arange(n,dtype=np.float32)/sr
        y=(.11*np.sin(2*np.pi*(170*t+6*t*t))+.035*np.sin(2*np.pi*440*t))*np.sin(np.pi*t/(n/sr))**2
        if i==4:y*=0
        y.astype('<f4').tofile(src/(key[3:]+'.f32'))
    t=np.arange(36000,dtype=np.float32)/24000
    (.15*np.sin(2*np.pi*(130*t+15*t*t))).astype('<f4').tofile(src/'dry24.f32')
tables=a.tables or a.output_dir/'tables';out=a.existing_output or a.output_dir/'kotlin'
if not a.existing_output:
    subprocess.run([sys.executable,str(ROOT/'scripts/generate-reference-data.py'),str(tables)],check=True)
    files=sorted((ROOT/'core/src/main/kotlin/com/hanzi/voicelab/core').glob('*.kt'));jar=a.output_dir/'parity.jar'
    subprocess.run(['kotlinc',*map(str,files),str(ROOT/'tests/ReferenceParity.kt'),'-include-runtime','-d',str(jar)],check=True)
    subprocess.run(['java','-Xmx1g','-jar',str(jar),str(tables),str(src),str(out)],check=True)
def metrics(a):
    f,p=welch(a.mean(axis=1),sr,nperseg=4096)
    return {'bass_pct':float(100*p[(f>=35)&(f<120)].sum()/p.sum()),'rms_dbfs':float(20*np.log10(np.sqrt(np.mean(a.astype(float)**2)))),'side_mid_db':float(20*np.log10(np.sqrt(np.mean(((a[:,0]-a[:,1])/2)**2))/np.sqrt(np.mean(a.mean(axis=1)**2))))}
rows=[]
for i,(key,preset) in enumerate(profiles.items()):
    slug=key[3:];f=src/(slug+'.f32');x=np.fromfile(f,'<f4');z=np.fromfile(out/(slug+'.f32'),'<f4').reshape(-1,2)
    y,v,b=mix(x,sr,preset,seed=83+i)
    if i==4:
        k=min(len(y),int(.65*sr));y[-k:]*=(np.linspace(1,0,k,dtype=np.float32)**1.2)[:,None]
    err=z-y;err_db=float(20*np.log10(max(1e-16,np.sqrt(np.mean(err.astype(float)**2)))));cor=float(np.corrcoef(z.flatten(),y.flatten())[0,1]);m1=metrics(y);m2=metrics(z)
    assert err_db < -80 and cor > .99999 and all(abs(m1[k]-m2[k])<.05 for k in m1),(slug,err_db,cor,m1,m2)
    rows.append({'profile':slug,'frames':len(y),'input_sha256':hashlib.sha256(f.read_bytes()).hexdigest(),'rms_error_dbfs':err_db,'pearson_correlation':cor,'python':m1,'kotlin':m2,'peak_abs_error':float(np.max(abs(err)))})
x=np.fromfile(src/'dry24.f32','<f4');z=np.fromfile(out/'resampled.f32','<f4');y=resample_poly(x,147,80);assert len(y)==len(z) and np.max(abs(y-z))<2e-6
report={'status':'HOST_NUMERICAL_PARITY_PASS','reference_engine_sha256':hashlib.sha256((ROOT/'docs/original_cold_mix/mix_voice.py').read_bytes()).hexdigest(),'numpy':np.__version__,'scipy':scipy.__version__,'input_type':'provided local dry audio' if a.input_dir else 'deterministic synthetic test signals','profiles':rows,'resampler_max_abs_error':float(np.max(abs(y-z))),'device_execution':'NOT_TESTED','perceptual_similarity':'NOT_TESTED'}
(a.output_dir/'reference-parity.json').write_text(json.dumps(report,indent=2)+'\n');print(json.dumps(report,indent=2))
