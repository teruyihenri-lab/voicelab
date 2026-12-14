"""Fit Giant or Granite from run 49375902103. Usage: fit-deep.py <artifact-directory> <giant|granite>. Generate input.f32 and tests/DeepCandidates.kt pitch files first."""
import json,sys,numpy as np
from scipy.signal import butter,sosfilt,stft,fftconvolve,firwin2
from pathlib import Path
D=Path(sys.argv[1]);E=sys.argv[2];SR=24000;N=1024;H=256
ref=np.fromfile(D/E/'reference.f32',dtype='<f4').astype(float);src=np.fromfile(D/'input.f32',dtype='<f4').astype(float);base=np.fromfile(D/E/'local.f32',dtype='<f4').astype(float)
L=len(ref);split=L//2
def filt(x,f,typ):return sosfilt(butter(2,f,fs=SR,btype=typ,output='sos'),x)
def rms(x):return np.sqrt(np.mean(x*x))
def env(x,step=240):return np.log(np.sqrt(np.mean(x[:len(x)//step*step].reshape(-1,step)**2,axis=1))+1e-4)
def alignment(x):
    a=env(ref[:split]);b=env(x);a-=a.mean();cs=[]
    for i in range(100,301):
        q=b[i:i+len(a)];q=q-q.mean();cs.append(np.dot(a,q)/max(np.linalg.norm(a)*np.linalg.norm(q),1e-10))
    i=np.argmax(cs)+100;return i*240,float(max(cs))
def spec(x):
    _,_,a=stft(x,SR,nperseg=N,noverlap=N-H);return abs(a)
def norm(x):return x/max(rms(x),1e-12)
R=spec(norm(ref));train=np.arange(R.shape[1])*H<split;test=~train
active=R.max(axis=0)>.015*R.max();train&=active;test&=active
freq=np.linspace(0,12000,R.shape[0]);points=np.array([0,47,94,188,375,750,1500,3000,6000,9000,12000])
def scores(S):
    d=20*np.log10(np.maximum(R,1e-5))-20*np.log10(np.maximum(S,1e-5));return float(np.sqrt(np.mean(d[:,train]**2))),float(np.sqrt(np.mean(d[:,test]**2)))
def aligned(x,off):return x[off:off+L]
def evaluate(x):
    off,cor=alignment(x);a=aligned(x,off);return (*scores(spec(norm(a))),off,cor)
print('baseline',evaluate(base),flush=True)
dry=filt(src,1400,'highpass');dry=norm(dry);records=[]
for p in sorted(D.glob('pitch-*.f32')):
    st=float(p.stem[6:]);wet=np.fromfile(p,dtype='<f4').astype(float);wet=norm(filt(wet,35,'highpass'))
    for mix in [0,.03,.07,.12,.20]:
        x=wet+mix*dry;off,cor=alignment(x);S=spec(norm(aligned(x,off)))
        ratio=20*np.log10(np.maximum(R[:,train],1e-5))-20*np.log10(np.maximum(S[:,train],1e-5));med=np.median(ratio,axis=1)
        gains=[]
        for f in points:
            width=max(40,f*.45);mask=(freq>=max(0,f-width))&(freq<=f+width);gains.append(float(np.median(med[mask])))
        gains=np.clip(gains,-15,15);gains-=gains[4];gains=np.clip(gains,-18,18)
        taps=firwin2(129,points/(SR/2),10**(gains/20))
        y=fftconvolve(x,taps,mode='same');a=aligned(y,off);s=scores(spec(norm(a)));records.append((s[0],s[1],st,mix,off,cor,gains.tolist(),taps.tolist()))
    print(st,min(v[:6] for v in records if v[2]==st),flush=True)
if len(records)!=145:raise SystemExit('Expected all 145 fit candidates')
records.sort(key=lambda t:t[0])
best=records[0];(D/E/'fit-result.json').write_text(json.dumps({'base':evaluate(base),'best':best,'candidates':len(records),'top10':[r[:7] for r in records[:10]]},indent=2,default=lambda v:v.item()))
print('best',best[:7])
