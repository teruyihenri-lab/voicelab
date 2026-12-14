"""Private evaluation: acquire pinned, publicly shared community RVC weights.
No website API, tokens, private weights, FAISS index loading or unrestricted pickle.
Emit a pack only after real CPU speech inference. Rights and listening review remain necessary.
"""
import hashlib
import json
import math
import pathlib
import shutil
import subprocess
import sys
import urllib.parse
import zipfile

ROOT = pathlib.Path.cwd()
WORK = ROOT / 'pack-work'
OUT = ROOT / 'verified-packs'
WORK.mkdir(exist_ok=True)
OUT.mkdir(exist_ok=True)
SCHEMA = 'hanzi-rvc-v2-f0-768-v1'
EXPORTER = '7e2ce5c4800010bbc7604968bd29b802534fac05'
COMMON = [
    ('contentvec.onnx', 'https://huggingface.co/wok000/weights_gpl/resolve/d1b578cfcdf944dd3910786f7604754c79234b36/content-vec/contentvec-f.onnx', '4b31ed3d95a568fab7952de923ff7f7d3d17128ea6fce69f665509d24c3156db', 378550151),
    ('rmvpe.onnx', 'https://huggingface.co/wok000/weights_gpl/resolve/d1b578cfcdf944dd3910786f7604754c79234b36/rmvpe/rmvpe_20231006.onnx', '84f0586308e36157f75b77c8591bf636d6719c0c4ba95f8faf3df479e7566219', 362003174),
]
CANDIDATES = [
    dict(id='mr-krabs-community', title='Mr. Krabs (community)', category='Cartoons', repo='quichequill/RVC-V2_Models', revision='c18737b660a5a615bc91cfe1cb851fe359376a55', filename='Mr. Krabs.zip', sha256='7818540913d01ab047d5d700d1fd0d6a30fd1ec151773b11fcaf57f22149ff1f', bytes=61214520, license='openrail; private evaluation, rights review required', target=120.0),
    dict(id='minecraft-villager-community', title='Minecraft Villager (community)', category='Games', repo='kellermp4/RVC-Models', revision='7f5f1800b7fa043f83fc858adf4adfaa8a30c9ed', filename='Villager (Minecraft) - Weights.gg Model.zip', sha256='02c799ee9dfd5351949b2c80a2ddaab0c942e83b8855ff9b7b46782a0619950d', bytes=60610423, license='openrail; private evaluation, rights review required', target=150.0),
]

def sha(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f, 'sha256').hexdigest()

def fetch(url, dest, expected, size):
    if not (dest.is_file() and dest.stat().st_size == size and sha(dest) == expected):
        part = dest.with_suffix(dest.suffix + '.partial')
        subprocess.run(['curl', '-fL', '--retry', '2', '--connect-timeout', '30', '--max-time', '300', '--max-filesize', str(size), url, '-o', str(part)], check=True)
        assert part.stat().st_size == size and sha(part) == expected, f'Hash mismatch: {url}'
        part.replace(dest)
    return dest

def session(path):
    import onnxruntime as ort
    options = ort.SessionOptions()
    options.intra_op_num_threads = 4
    options.inter_op_num_threads = 1
    return ort.InferenceSession(str(path), sess_options=options, providers=['CPUExecutionProvider'])

def export(candidate, dry, features, pitch):
    import numpy as np
    import torch
    import onnx
    from scipy.io import wavfile
    from voice_changer.RVC.onnxExporter.SynthesizerTrnMs768NSFsid_ONNX import SynthesizerTrnMs768NSFsid_ONNX
    ident = candidate['id']
    url = 'https://huggingface.co/{}/resolve/{}/{}'.format(candidate['repo'], candidate['revision'], urllib.parse.quote(candidate['filename']))
    archive = fetch(url, WORK / (ident + '.zip'), candidate['sha256'], candidate['bytes'])
    checkpoint_path = WORK / (ident + '.pth')
    with zipfile.ZipFile(archive) as z:
        entries = [e for e in z.infolist() if e.filename.lower().endswith('.pth') and not e.is_dir()]
        assert len(entries) == 1, f'{ident}: ambiguous weights'
        e = entries[0]
        assert 1_000_000 < e.file_size < 250_000_000
        with z.open(e) as f, checkpoint_path.open('wb') as o:
            shutil.copyfileobj(f, o)
    torch.manual_seed(741)
    ck = torch.load(checkpoint_path, map_location='cpu', weights_only=True)
    assert isinstance(ck, dict) and isinstance(ck.get('weight'), dict)
    assert ck.get('version') == 'v2' and int(ck.get('f0', 1)) == 1, f'{ident}: incompatible RVC architecture'
    config = list(ck['config'])
    weights = ck['weight']
    assert len(config) == 18 and all(isinstance(v, torch.Tensor) for v in weights.values())
    assert weights['enc_p.emb_phone.weight'].shape[1] == 768
    config[-3] = weights['emb_g.weight'].shape[0]
    rate = int(config[-1]); assert rate in (32000, 40000, 48000)
    net = SynthesizerTrnMs768NSFsid_ONNX(*config, is_half=False).eval().cpu()
    bad = net.load_state_dict(weights, strict=False)
    assert all(x.startswith('enc_q.') for x in bad.missing_keys + bad.unexpected_keys), bad
    n = 64
    args = (torch.randn(1,n,768), torch.tensor([n],dtype=torch.int64), torch.full((1,n),25,dtype=torch.int64), torch.full((1,n),candidate['target'],dtype=torch.float32), torch.tensor([0],dtype=torch.int64))
    model = WORK / (ident + '.onnx')
    with torch.inference_mode():
        torch.onnx.export(net,args,str(model),input_names=['feats','p_len','pitch','pitchf','sid'],output_names=['audio'],dynamic_axes={'feats':{1:'frames'},'pitch':{1:'frames'},'pitchf':{1:'frames'},'audio':{0:'samples'}},opset_version=17,do_constant_folding=True,dynamo=False)
    onnx.checker.check_model(str(model))
    graph = onnx.load(str(model),load_external_data=False)
    assert not any(t.data_location == onnx.TensorProto.EXTERNAL for t in graph.graph.initializer), 'External weights unsupported'
    del graph, net, ck, weights
    synth = session(model)
    assert {t.name for t in synth.get_inputs()} == {'feats','p_len','pitch','pitchf','sid'}
    n = min(features.shape[1], pitch.size)
    voiced = pitch[(pitch > 50) & (pitch < 600)]
    assert voiced.size > 20
    gap = float(12 * np.log2(candidate['target'] / np.median(voiced)))
    st = 0.0 if abs(gap) < 4.0 - 1e-10 else float(np.clip(gap, -12, 12))
    f0 = pitch[:n].copy() * 2**(st/12)
    mel = lambda f: 1127 * np.log1p(f/700)
    coarse = np.round(np.clip((mel(f0)-mel(50))*254/(mel(1100)-mel(50))+1,1,255)).astype(np.int64)
    y = synth.run(['audio'], {'feats':features[:,:n,:], 'p_len':np.array([n],np.int64), 'pitch':coarse[None,:], 'pitchf':f0.astype(np.float32)[None,:], 'sid':np.array([0],np.int64)})[0].reshape(-1)
    expected = round(len(dry) * rate / 16000)
    offset = rate // 2
    y = y[offset:min(len(y)-offset, offset+expected)]
    assert len(y) >= expected*.90 and np.isfinite(y).all() and np.sqrt(np.mean(y*y))>1e-4, f'{ident}: invalid speech output'
    y *= .86/max(float(np.max(np.abs(y))),1e-6)
    edge = min(rate//100,len(y)//2)
    y[:edge] *= np.linspace(0,1,edge); y[-edge:] *= np.linspace(1,0,edge)
    preview = OUT / (ident + '.wav')
    wavfile.write(preview, rate, (np.clip(y,-1,1)*32767).astype(np.int16))
    metadata = dict(schema=SCHEMA,id=ident,title=candidate['title'],category=candidate['category'],model_bytes=model.stat().st_size,sha256=sha(model),sample_rate=rate,target_pitch_hz=candidate['target'],speaker_id=0,source=url,license=candidate['license'])
    assert 0 < metadata['model_bytes'] <= 512*1024*1024
    properties = ''.join(f'{k}={v}\n' for k,v in metadata.items())
    pack = OUT / (ident + '.zip')
    with zipfile.ZipFile(pack,'w',compression=zipfile.ZIP_STORED) as z:
        z.writestr('voice.properties',properties); z.write(model,'voice.onnx')
    with zipfile.ZipFile(pack) as z:
        assert z.testzip() is None and set(z.namelist()) == {'voice.properties','voice.onnx'}
        with z.open('voice.onnx') as f: assert hashlib.file_digest(f,'sha256').hexdigest() == metadata['sha256']
    return dict(status='REAL_RVC_CPU_SPEECH_PASS',source=candidate,manifest=metadata,seconds=len(y)/rate,preview_sha256=sha(preview),pack_sha256=sha(pack),target_pitch_note='Published VoiceChange centre pitch used as reference; community model identity and acoustic match unverified',exporter=EXPORTER,site_equivalence=False,android_tested=False,redistribution_cleared=False)

def main():
    import torch
    import numpy as np
    from scipy.io import wavfile
    from scipy.signal import resample_poly
    torch.set_num_threads(4)
    sys.path.insert(0,str(ROOT/'upstream-rvc/server'))
    for name,url,digest,size in COMMON: fetch(url, WORK/name,digest,size)
    sr,x = wavfile.read(sys.argv[1]); assert x.ndim == 1
    x = x.astype(np.float32)/(32768 if x.dtype == np.int16 else 1)
    g = math.gcd(sr,16000); x = resample_poly(x,16000//g,sr//g).astype(np.float32)
    assert len(x)>16000 and np.isfinite(x).all()
    padded = np.pad(x,(8000,8000),mode='reflect').astype(np.float32)[None,:]
    hub = session(WORK/'contentvec.onnx'); rmvpe = session(WORK/'rmvpe.onnx')
    features = hub.run(['unit12'],{'audio':padded})[0]
    assert features.ndim == 3 and features.shape[0] == 1 and features.shape[-1] == 768
    features = np.repeat(features,2,axis=1).astype(np.float32)
    pitch = rmvpe.run(['pitchf'],{'waveform':padded,'threshold':np.array([.3],np.float32)})[0].reshape(-1).astype(np.float32)
    del hub,rmvpe
    records = []
    for candidate in CANDIDATES:
        try: records.append(export(candidate,x,features,pitch))
        except Exception as e:
            records.append(dict(status='FAIL',source=candidate,error=str(e)))
            (OUT/(candidate['id']+'.zip')).unlink(missing_ok=True)
            (OUT/(candidate['id']+'.wav')).unlink(missing_ok=True)
        finally:
            import gc; gc.collect()
        (OUT/'voice-pack-audit.json').write_text(json.dumps(records,indent=2)+'\n')
    assert all(r['status']=='REAL_RVC_CPU_SPEECH_PASS' for r in records), records
    print(json.dumps(records,indent=2))

if __name__ == '__main__': main()
