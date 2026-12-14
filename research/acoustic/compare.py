"""Compare float32 speech from the same input; do not infer identity from a score."""
import argparse
import hashlib
import json
from pathlib import Path

import numpy as np
from scipy.signal import correlate, correlation_lags, stft

RATE = 24000


def load(path):
    a = np.fromfile(path, dtype='<f4').astype(np.float64)
    if len(a) < RATE // 4 or not np.isfinite(a).all() or np.sqrt(np.mean(a*a)) < 1e-5:
        raise ValueError('invalid or silent speech output')
    return a


def db(a):
    return float(20*np.log10(max(np.sqrt(np.mean(a*a)), 1e-12)))


def compare(x, y):
    exact = x.shape == y.shape and np.array_equal(x, y)
    lags = correlation_lags(len(x), len(y), mode='full')
    c = correlate(x, y, mode='full', method='fft')
    keep = np.abs(lags) <= RATE//2
    lag = int(lags[keep][np.argmax(c[keep])])
    a, b = x[max(lag,0):], y[max(-lag,0):]
    n = min(len(a),len(b))
    if n < RATE//4:
        raise ValueError('insufficient overlap')
    a, b = a[:n], b[:n]
    # Normalize overall level only. Preserve timing, pitch and spectral differences.
    a = a/max(np.linalg.norm(a),1e-12)
    b = b/max(np.linalg.norm(b),1e-12)
    corr = float(np.clip(np.dot(a,b),-1,1))
    _,_,A = stft(a,fs=RATE,nperseg=1024,noverlap=768)
    _,_,B = stft(b,fs=RATE,nperseg=1024,noverlap=768)
    active = np.maximum(np.max(abs(A),axis=0),np.max(abs(B),axis=0)) > max(np.max(abs(A)),np.max(abs(B)))*0.01
    spec = float(np.sqrt(np.mean((20*np.log10(np.maximum(abs(A[:,active]),1e-7))-20*np.log10(np.maximum(abs(B[:,active]),1e-7)))**2)))
    return dict(exact_samples=bool(exact),reference_seconds=len(x)/RATE,local_seconds=len(y)/RATE,reference_rms_dbfs=db(x),local_rms_dbfs=db(y),alignment_lag_samples=lag,overlap_fraction=n/max(len(x),len(y)),level_matched_correlation=corr,log_spectral_distance_db=spec,verdict='EXACT_ON_THIS_FIXTURE' if exact else 'DIFFERENT_ON_THIS_FIXTURE',listening_review_required=not exact)


def main():
    p=argparse.ArgumentParser();p.add_argument('reference',type=Path);p.add_argument('local',type=Path);p.add_argument('report',type=Path);args=p.parse_args()
    records=[]
    for r in sorted(args.reference.glob('*.f32')):
        q=args.local/r.name
        if not q.is_file():continue
        try:
            record=compare(load(r),load(q))
            record.update(profile=r.stem,reference_sha256=hashlib.sha256(r.read_bytes()).hexdigest(),local_sha256=hashlib.sha256(q.read_bytes()).hexdigest())
        except ValueError as e:
            record=dict(profile=r.stem,verdict='INVALID_OUTPUT',error=str(e))
        records.append(record)
    args.report.write_text(json.dumps(dict(sample_rate=RATE,scope='same synthetic speech; original desktop reference only when capture succeeded',records=records,all_catalogue_verified=False),indent=2)+'\n')
    if not records: raise SystemExit('No reference/local pairs available')
    for r in records: print(r['profile'],r['verdict'])

if __name__=='__main__': main()
