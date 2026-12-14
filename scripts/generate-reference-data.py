#!/usr/bin/env python3
"""Build original-engine coefficient and RNG tables using the exact upstream DSP recipe.
These are synthesis parameters/noise, not prerecorded music or speech.
Requires pinned NumPy and SciPy on build host only, not Android.
"""
import json, hashlib, pathlib, struct, sys
import numpy as np
import scipy
from scipy import signal
root=pathlib.Path(__file__).resolve().parents[1]
source=root/'docs/original_cold_mix/mix_voice.py'
assert hashlib.sha256(source.read_bytes()).hexdigest()=='07555eceb1c6388ab892700bbde38c32937ce181cbf412093474402f10bca2af'
profiles=json.loads((source.parent/'cold_mix_presets.json').read_text())
sr=44100
frames=20*sr
# Noise stream contains all region draws plus two complete 1.65-second impact draws.
count=2*frames+2*int(sr*1.65)
dest=pathlib.Path(sys.argv[1]) if len(sys.argv)>1 else root/'app/src/main/assets/models/coldmix'
dest.mkdir(parents=True,exist_ok=True)
def sos(cut,btype,order=2):
    return signal.butter(order,cut,fs=sr,btype=btype,output='sos').astype('<f8')
for i,(name,p) in enumerate(profiles.items()):
    seed=83+i
    rng=np.random.default_rng(seed)
    phase=rng.uniform(0,2*np.pi,8).astype('<f8')
    noise=rng.standard_normal(count,dtype=np.float32).astype('<f4')
    matrices=[sos([p['voice_highpass'],p['voice_lowpass']],'bandpass'),sos([130,330],'bandpass'),sos([1700,3900],'bandpass'),sos([180,4200],'bandpass'),sos([120,760],'bandpass'),sos(p['music_lowpass'],'lowpass',3),sos(p['pad_highpass'],'highpass',3) if p.get('pad_highpass',0)>0 else np.empty((0,6),dtype='<f8'),sos([85,1600],'bandpass')]
    path=dest/(name+'.bin')
    with path.open('wb') as f:
        f.write(b'COLDMIX1'); f.write(struct.pack('<5i',sr,frames,count,seed,len(matrices))); f.write(phase.tobytes())
        for m in matrices:
            f.write(struct.pack('<i',len(m)));f.write(m.tobytes())
        rr=np.random.default_rng(seed)
        for ch in range(2):
            N=int(sr*p['reverb_seconds']);ir=np.zeros(max(N,2),np.float32)
            delays=np.linspace(.019,p['reverb_seconds']*.97,75)
            delays+=rr.uniform(-.007,.007,len(delays))
            for d in delays:
                k=int(d*sr)
                if 0<k<len(ir):ir[k]+=float(rr.choice([-1,1])*np.exp(-5*d/p['reverb_seconds']))
            ir/=max(np.sqrt(np.sum(ir**2)),1e-6)
            idx=np.flatnonzero(ir)
            f.write(struct.pack('<i',len(idx)))
            for k in idx:f.write(struct.pack('<if',int(k),float(ir[k])))
        f.write(noise.tobytes())
    print(name,path.stat().st_size,hashlib.sha256(path.read_bytes()).hexdigest())
print('Reference coefficient generation',np.__version__,scipy.__version__)
