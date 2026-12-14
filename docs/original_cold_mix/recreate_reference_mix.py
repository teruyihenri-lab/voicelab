#!/usr/bin/env python3
"""Recreate the five sequential reference-style regions using the supplied estimated stem."""
import argparse,json
from pathlib import Path
import numpy as np
import soundfile as sf
from mix_voice import mix, PRESETS
p=argparse.ArgumentParser()
p.add_argument("dialogue",type=Path);p.add_argument("output_dir",type=Path)
a=p.parse_args()
x,sr=sf.read(a.dialogue,dtype="float32",always_2d=True)
x=x.mean(axis=1)
bounds=[0,10.85,16.75,24.85,35.8,len(x)/sr]
if bounds[-1]<35.9:raise SystemExit("This reconstruction expects the reference timeline.")
a.output_dir.mkdir(parents=True,exist_ok=False)
parts=[];voices=[];music=[]
for i,(name,preset) in enumerate(json.loads(PRESETS.read_text()).items()):
    s=x[int(bounds[i]*sr):int(bounds[i+1]*sr) if i<4 else len(x)].copy()
    if i==4:s*=0
    y,v,b=mix(s,sr,preset,seed=83+i)
    if i==4:
        k=min(len(y),int(.65*sr))
        fade=np.linspace(1,0,k,dtype=np.float32)**1.2
        y[-k:]*=fade[:,None]; b[-k:]*=fade[:,None]
    parts.append(y);voices.append(v);music.append(b)
    sf.write(a.output_dir/(name+".wav"),y,sr,subtype="PCM_24")
for name,arr in [("00_complete_reference_style_remix",parts),("processed_dialogue",voices),("original_cinematic_music_fx",music)]:
    sf.write(a.output_dir/(name+".wav"),np.concatenate(arr),sr,subtype="PCM_24")
print("Five regions rebuilt.")
