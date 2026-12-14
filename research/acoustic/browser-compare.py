"""Diagnostic comparison of browser reference against local output.
Browser media recording may be lossy, and microphone start offset varies.
No score here proves identical algorithms or model identity."""
import argparse, json, hashlib
from pathlib import Path
import numpy as np
from scipy.signal import correlate, stft

SR=24000
HOP=240

def load(p):
    x=np.fromfile(p,dtype='<f4').astype(np.float64)
    if len(x)<SR or not np.isfinite(x).all() or np.sqrt(np.mean(x*x))<1e-5:
        raise ValueError(f'Invalid or silent audio: {p.name}')
    return x

def envelope(x):
    x=x[:len(x)//HOP*HOP].reshape(-1,HOP)
    return np.log(np.sqrt(np.mean(x*x,axis=1))+1e-4)

def stats(x):
    return dict(seconds=len(x)/SR,peak=float(np.max(abs(x))),rms_dbfs=float(20*np.log10(np.sqrt(np.mean(x*x)))))

def align(ref,loc):
    a=envelope(ref);b=envelope(loc)
    if len(b)<len(a):raise ValueError('Local fixture shorter than reference recording')
    a=a-a.mean()
    c=correlate(b,a,mode='valid',method='fft')
    n=len(a)
    sums=np.convolve(b,np.ones(n),mode='valid')
    sums2=np.convolve(b*b,np.ones(n),mode='valid')
    norm=np.sqrt(np.maximum(sums2-sums*sums/n,1e-10))*max(np.linalg.norm(a),1e-10)
    score=c/norm
    j=int(np.argmax(score))
    return j*HOP,float(np.clip(score[j],-1,1))

def main():
    p=argparse.ArgumentParser()
    p.add_argument('reference',type=Path);p.add_argument('local',type=Path);p.add_argument('out',type=Path)
    args=p.parse_args()
    ref=load(args.reference);loc=load(args.local)
    offset,envcorr=align(ref,loc)
    n=min(len(ref),len(loc)-offset)
    a=ref[:n];b=loc[offset:offset+n]
    a=a/max(np.sqrt(np.mean(a*a)),1e-12);b=b/max(np.sqrt(np.mean(b*b)),1e-12)
    _,_,A=stft(a,fs=SR,nperseg=1024,noverlap=768)
    _,_,B=stft(b,fs=SR,nperseg=1024,noverlap=768)
    active=np.maximum(np.max(abs(A),axis=0),np.max(abs(B),axis=0))>0.015*max(np.max(abs(A)),np.max(abs(B)))
    lsd=float(np.sqrt(np.mean((20*np.log10(np.maximum(abs(A[:,active]),1e-5))-20*np.log10(np.maximum(abs(B[:,active]),1e-5)))**2)))
    out=dict(status='REFERENCE_AND_LOCAL_AUDIO_MEASURED',sample_rate=SR,reference=stats(ref),local=stats(loc),reference_sha256=hashlib.sha256(args.reference.read_bytes()).hexdigest(),local_sha256=hashlib.sha256(args.local.read_bytes()).hexdigest(),estimated_offset_seconds=offset/SR,log_rms_envelope_correlation=envcorr,log_spectral_distance_db=lsd,aligned_seconds=n/SR,exact_parity_established=False,listening_review_required=True,limitations=['Unknown browser mic/recording latency and possible audio processing','Browser recording codec may be lossy','An envelope alignment can be ambiguous for repeating input','Browser and desktop/web-server algorithms may differ'])
    args.out.write_text(json.dumps(out,indent=2)+'\n')
    print(json.dumps(out,indent=2))
if __name__=='__main__':main()
