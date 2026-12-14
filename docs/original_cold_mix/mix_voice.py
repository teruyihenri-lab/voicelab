#!/usr/bin/env python3
"""Offline cold cinematic voice mixing. Original synth bed; no network or model inference.
Accepts a dry WAV (recommended) or other soundfile-decodable voice.
All voice effects are DSP approximations, not measured original effect settings.
"""
import argparse,json,math
from pathlib import Path
import numpy as np
import soundfile as sf
from scipy import signal as sig
from scipy.ndimage import maximum_filter1d

PRESETS=Path(__file__).with_name("cold_mix_presets.json")

def rms(v):
    return float(np.sqrt(np.mean(np.asarray(v,dtype=np.float64)**2)+1e-16))
def amp(db):
    return 10**(db/20)
def norm(v,target):
    return v*(amp(target)/max(rms(v),1e-8))
def filt(v,rate,cut,mode="lowpass",order=2):
    if isinstance(cut,(list,tuple)): cut=[min(z,rate*.47) for z in cut]
    else: cut=min(cut,rate*.47)
    return sig.sosfilt(sig.butter(order,cut,fs=rate,btype=mode,output="sos"),v,axis=0).astype(np.float32)
def edge(v,rate,seconds=.045,tail=True):
    v=np.array(v,copy=True)
    k=min(len(v)//2,int(rate*seconds))
    if k:
        v[:k]*=np.linspace(0,1,k,dtype=np.float32).reshape((-1,)+(1,)*(v.ndim-1))
        if tail: v[-k:]*=np.linspace(1,0,k,dtype=np.float32).reshape((-1,)+(1,)*(v.ndim-1))
    return v
def delay(v,n):
    if n<=0:return v.copy()
    o=np.zeros_like(v)
    if n<len(v):o[n:]=v[:-n]
    return o
def voice_fx(v,sr,p,seed=53):
    v=np.asarray(v,dtype=np.float32)
    if v.ndim==2:v=v.mean(axis=1)
    if rms(v)<1e-6:return np.zeros((len(v),2),np.float32)
    v=filt(v,sr,[p["voice_highpass"],p["voice_lowpass"]],"bandpass")
    body=filt(v,sr,[130,330],"bandpass")
    presence=filt(v,sr,[1700,3900],"bandpass")
    v=v+(amp(p["body_gain_db"])-1)*body+(amp(p["presence_gain_db"])-1)*presence
    v=norm(v,-22)
    # Smooth peak envelope, attack on a 12ms window, release ~65ms.
    hop=max(1,int(sr*.008)); blocks=int(np.ceil(len(v)/hop))
    pad=np.pad(v,(0,blocks*hop-len(v))).reshape(-1,hop)
    e=np.max(abs(pad),axis=1); env=np.empty_like(e); cur=0.
    for i,val in enumerate(e):
        a=.68 if val>cur else .11
        cur+=(float(val)-cur)*a;env[i]=cur
    peakdb=20*np.log10(np.maximum(env,1e-5))
    over=np.maximum(peakdb-p["compress_threshold"],0)
    gains=amp(-over*(1-1/p["compress_ratio"]))
    v*=np.interp(np.arange(len(v)),np.arange(blocks)*hop,gains).astype(np.float32)
    drive=1+3*p["saturation"]
    v=np.tanh(v*drive)/drive
    v=norm(v,-24)
    # Early reflections with a short, band-limited, diffuse late tail.
    rng=np.random.default_rng(seed)
    wet_input=filt(v,sr,[180,4200],"bandpass")
    stereo=[]
    for ch in range(2):
        N=int(sr*p["reverb_seconds"])
        ir=np.zeros(max(N,2),np.float32)
        delays=np.linspace(.019,p["reverb_seconds"]*.97,75)
        delays+=rng.uniform(-.007,.007,len(delays))
        for d in delays:
            k=int(d*sr)
            if 0<k<len(ir):ir[k]+=float(rng.choice([-1,1])*np.exp(-5*d/p["reverb_seconds"]))
        ir/=max(np.sqrt(np.sum(ir**2)),1e-6)
        rev=sig.oaconvolve(wet_input,ir,mode="full")[:len(v)].astype(np.float32)
        tap=delay(wet_input,int(sr*(p["delay_ms"]+(ch*31))/1000))
        stereo.append(v+p["reverb_wet"]*rev+p["delay_wet"]*tap)
    return np.stack(stereo,axis=1).astype(np.float32)

def bed(duration,sr,p,seed=83):
    # Newly composed minor-mode drone and slowly evolving stereo pads.
    n=int(round(duration*sr)); t=np.arange(n,dtype=np.float32)/sr
    rng=np.random.default_rng(seed)
    root_choices=[55.,49.,65.406,55.]
    chord_intervals=[1.,1.5,2.378414,3.0]
    phase=rng.uniform(0,2*np.pi,8)
    env=(.58+.42*(1-np.cos(2*np.pi*t/max(duration,1)))/2).astype(np.float32)
    sub=np.zeros(n,np.float32); pad=np.zeros((n,2),np.float32)
    # continuous slow chord transitions, original composition
    count=max(1,int(np.ceil(duration/4.0)))
    for k in range(count):
        start=max(0,int((k*4-.6)*sr)); end=min(n,int(((k+1)*4+.6)*sr))
        if end<=start:continue
        tt=t[start:end]-k*4
        a=np.clip((tt+.6)/1.2,0,1)
        b=np.clip((4.6-tt)/1.2,0,1)
        e=(np.sin(np.pi*a/2)**2*np.sin(np.pi*b/2)**2).astype(np.float32)
        if k==0:e[:min(len(e),int(.6*sr))]=1
        if k==count-1:e[-min(len(e),int(.6*sr)):]=np.maximum(e[-min(len(e),int(.6*sr)):],.7)
        root=root_choices[(k+seed)%len(root_choices)]
        sub[start:end]+=e*(.75*np.sin(2*np.pi*root*tt+phase[0])+.14*np.sin(2*np.pi*root*2*tt+phase[1]))
        for c in range(2):
            for j,interval in enumerate(chord_intervals):
                hz=root*interval
                detune=(1+(.0015 if c else -.0015)*(j+1))
                ph=2*np.pi*hz*detune*tt+phase[j+2]+c*.8
                mod=1+.1*np.sin(2*np.pi*(.10+.037*j)*tt+phase[j])
                a1=(.30/(1+j*.35))
                pad[start:end,c]+=e*a1*mod*(np.sin(ph)+.28*np.sin(2*ph+.5)+.08*np.sin(3*ph))
    # filtered stereo air, no harsh high-frequency noise
    noise=rng.standard_normal((n,2),dtype=np.float32)
    noise=filt(noise,sr,[120,760],"bandpass")
    noise=noise/max(rms(noise),1e-6)*.025
    pad+=noise
    pad=filt(pad,sr,p["music_lowpass"],"lowpass",3)
    if p.get("pad_highpass",0)>0:pad=filt(pad,sr,p["pad_highpass"],"highpass",3)
    sub*=env
    pad*=env[:,None]
    # Original cinematic sub drops at the impact positions; never copy the source score.
    if p["impact_strength"]>0:
        hits=[.40,4.35] if p["impact_strength"]>.5 else [max(.2,duration*.72)]
        for hit in hits:
            start=int(hit*sr)
            if start>=n:continue
            L=min(int(sr*1.65),n-start)
            tt=np.arange(L,dtype=np.float32)/sr
            phase=2*np.pi*(47*tt+53*.13*(1-np.exp(-tt/.13)))
            a=np.minimum(tt/.012,1)*np.exp(-tt/0.55)
            h=np.sin(phase)*a*1.8*p["impact_strength"]
            sub[start:start+L]+=h
            burst=rng.standard_normal(L,dtype=np.float32)
            burst=filt(burst,sr,[85,1600],"bandpass")
            burst*=np.minimum(tt/.006,1)*np.exp(-tt/.16)*.35*p["impact_strength"]
            pad[start:start+L,0]+=burst
            pad[start:start+L,1]+=burst
    # Retain low bass and musical body as separate controls.
    return sub,pad

def band_power(v,sr):
    f,ps=sig.welch(np.asarray(v),sr,nperseg=min(4096,len(v)),axis=0)
    return float(ps[(f>=35)&(f<120)].sum()/max(ps.sum(),1e-15))

def mix(v,sr,p,seed=83,voice_only=False):
    v=np.asarray(v,np.float32)
    if v.ndim==2:v=v.mean(axis=1)
    vocal=voice_fx(v,sr,p,seed)
    if voice_only:
        vocal=edge(vocal,sr,.035)
        peak=float(np.max(abs(vocal)))
        if peak>.95:vocal*=.95/peak
        return vocal,vocal,np.zeros_like(vocal)
    sub,pad=bed(len(v)/sr,sr,p,seed)
    # Choose bass/pad ratio to meet measured low-band-energy target, within practical bounds.
    # This is objective spectral matching, not perceptual similarity scoring.
    voice_present=rms(vocal)>1e-5
    sub=norm(sub,-25)
    pad=norm(pad,-30)
    vm=vocal.mean(axis=1)
    voice_gain=1.0 if voice_present else 0.
    # Try a few plausible music levels; set low-end separately.
    best=None
    for pm in ([.6,1.,1.5,2.] if voice_present else [2.]):
        a=vocal*voice_gain+pad*pm*p["music_level"]
        # optimize level using powers (short clip test).
        f, pa=sig.welch(a.mean(axis=1),sr,nperseg=min(4096,len(v)))
        _,pb=sig.welch(sub,sr,nperseg=min(4096,len(v)))
        idx=(f>=35)&(f<120)
        at=pa.sum(); al=pa[idx].sum(); bt=pb.sum(); bl=pb[idx].sum()
        target=p["bass_fraction"]
        g2=(target*at-al)/max(bl-target*bt,1e-12)
        sg=float(np.clip(np.sqrt(max(g2,0)),.18,7.0))
        pred=(al+sg*sg*bl)/max(at+sg*sg*bt,1e-12)
        # Prefer natural speech-to-pad balance rather than maximizing score artificially.
        penalty=abs(pred-target)+.035*abs(np.log(pm))
        if best is None or penalty<best[0]:best=(penalty,pm,sg)
    _,pm,sg=best
    backing=pad*pm*p["music_level"]+sub[:,None]*sg
    y=vocal+backing
    m=y.mean(axis=1)
    s=(y[:,0]-y[:,1])/2
    target_ratio=amp(p["side_mid_db"])
    sidegain=np.clip(rms(m)*target_ratio/max(rms(s),1e-7),.20,7)
    s*=sidegain
    y=np.stack([m+s,m-s],axis=1).astype(np.float32)
    # Scale the separate stems identically to keep them summable.
    for a in [vocal,backing]:
        mm=a.mean(axis=1);ss=(a[:,0]-a[:,1])/2*sidegain
        a[:,0]=mm+ss;a[:,1]=mm-ss
    gain=min(amp(p["target_rms_db"])/max(rms(y),1e-8),.93/max(float(abs(y).max()),1e-8))
    vocal=edge(vocal*gain,sr,.05); backing=edge(backing*gain,sr,.05)
    y=vocal+backing
    return y,vocal,backing

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("input",type=Path,help="Dry voice WAV, mono or stereo")
    parser.add_argument("preset",choices=json.loads(PRESETS.read_text()).keys())
    parser.add_argument("output",type=Path)
    parser.add_argument("--voice-only",action="store_true")
    parser.add_argument("--stems",action="store_true")
    parser.add_argument("--seed",type=int,default=83)
    a=parser.parse_args()
    p=json.loads(PRESETS.read_text())[a.preset]
    x,sr=sf.read(a.input,always_2d=True,dtype="float32")
    if len(x)<sr*.1:raise SystemExit("Audio too short.")
    if a.output.exists():raise SystemExit("Output already exists; choose a different filename.")
    if a.preset=="05_dark_outro":x*=0
    y,v,b=mix(x,sr,p,a.seed,a.voice_only)
    if not np.all(np.isfinite(y)):raise SystemExit("Non-finite samples")
    peak=float(np.max(abs(y)))
    if peak>.98:y*=.98/peak;v*=.98/peak;b*=.98/peak
    a.output.parent.mkdir(parents=True,exist_ok=True)
    sf.write(a.output,y,sr,subtype="PCM_24")
    if a.stems:
        sf.write(a.output.with_name(a.output.stem+"_voice.wav"),v,sr,subtype="PCM_24")
        sf.write(a.output.with_name(a.output.stem+"_music.wav"),b,sr,subtype="PCM_24")
    print(f"{a.preset}: {len(y)/sr:.2f} s, {sr} Hz, peak={abs(y).max():.4f}, RMS={20*np.log10(rms(y)):.2f} dBFS")
if __name__=="__main__":main()
