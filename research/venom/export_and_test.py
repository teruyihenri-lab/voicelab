"""Research only. Public community model, not confirmed to be VoiceChange's exact model.
All checkpoint loads use weights_only=True. No FAISS index deserialization."""
import hashlib, json, pathlib, sys, subprocess, zipfile, urllib.request, shutil, math
import numpy as np
from scipy.io import wavfile
from scipy.signal import resample_poly
import onnxruntime as ort
ROOT=pathlib.Path.cwd()
MODEL=ROOT/'rvc-models'; OUT=ROOT/'research-output'
MODEL.mkdir(exist_ok=True); OUT.mkdir(exist_ok=True)
def digest(p):
    with open(p,'rb') as f: return hashlib.file_digest(f,'sha256').hexdigest()
def get_public(repo, path, dest, revision=None):
    url='https://huggingface.co/api/models/'+repo+('/revision/'+revision if revision else '')+'?blobs=true'
    with urllib.request.urlopen(url,timeout=60) as f: m=json.load(f)
    assert not m.get('private') and not m.get('gated'), 'Model is not public ungated'
    item=next(x for x in m['siblings'] if x['rfilename']==path)
    expected=item.get('lfs',{}).get('sha256')
    assert expected and len(expected)==64, 'No LFS digest available'
    sha=m['sha']
    download='https://huggingface.co/'+repo+'/resolve/'+sha+'/'+path
    subprocess.run(['curl','-fL','--retry','2','--connect-timeout','30','--max-time','300',download,'-o',str(dest)],check=True)
    actual=digest(dest); assert actual==expected,(path,actual,expected)
    return dict(repository=repo,path=path,revision=sha,sha256=actual,bytes=dest.stat().st_size,license=(m.get('cardData') or {}).get('license'),url=download)
def session(p):
    so=ort.SessionOptions(); so.intra_op_num_threads=4; so.inter_op_num_threads=1
    return ort.InferenceSession(str(p),sess_options=so,providers=['CPUExecutionProvider'])
def acquire():
    import torch, onnx
    torch.set_num_threads(4);torch.manual_seed(741)
    records=[]
    zpath=MODEL/'venom-source.zip'
    records.append(get_public('Homiebear/VenomMovieV8','VenomMovieV8.zip',zpath,'5d0f38cb172494414b8f0789a1801f6842ede599'))
    assert records[0]['license']=='openrail'
    with zipfile.ZipFile(zpath) as z:
        candidates=[x for x in z.infolist() if x.filename.lower().endswith('.pth') and not x.is_dir()]
        assert len(candidates)==1,[x.filename for x in candidates]
        member=candidates[0]; assert member.file_size<250_000_000 and member.file_size>1_000_000
        with z.open(member) as f, open(MODEL/'venom.pth','wb') as o: shutil.copyfileobj(f,o)
    checkpoint=torch.load(MODEL/'venom.pth',map_location='cpu',weights_only=True)
    assert isinstance(checkpoint,dict) and isinstance(checkpoint.get('weight'),dict)
    assert checkpoint.get('version')=='v2' and int(checkpoint.get('f0',1))==1, 'Expected v2 pitch-conditioned model'
    config=list(checkpoint['config']); assert len(config)==18
    weights=checkpoint['weight']; assert all(isinstance(v,torch.Tensor) for v in weights.values())
    config[-3]=weights['emb_g.weight'].shape[0]
    sr=int(config[-1]); assert sr in (32000,40000,48000)
    assert weights['enc_p.emb_phone.weight'].shape[1]==768
    sys.path.insert(0,str(ROOT/'upstream-rvc/server'))
    from voice_changer.RVC.onnxExporter.SynthesizerTrnMs768NSFsid_ONNX import SynthesizerTrnMs768NSFsid_ONNX
    net=SynthesizerTrnMs768NSFsid_ONNX(*config,is_half=False).eval().cpu()
    bad=net.load_state_dict(weights,strict=False)
    assert all(x.startswith('enc_q.') for x in bad.missing_keys),bad.missing_keys
    assert all(x.startswith('enc_q.') for x in bad.unexpected_keys),bad.unexpected_keys
    frames=64
    args=(torch.randn(1,frames,768),torch.tensor([frames],dtype=torch.int64),torch.full((1,frames),25,dtype=torch.int64),torch.full((1,frames),85.,dtype=torch.float32),torch.tensor([0],dtype=torch.int64))
    with torch.inference_mode():
        torch.onnx.export(net,args,str(MODEL/'venom.onnx'),input_names=['feats','p_len','pitch','pitchf','sid'],output_names=['audio'],dynamic_axes={'feats':{1:'frames'},'pitch':{1:'frames'},'pitchf':{1:'frames'},'audio':{0:'samples'}},opset_version=17,do_constant_folding=True,dynamo=False)
    onnx.checker.check_model(str(MODEL/'venom.onnx'))
    test=session(MODEL/'venom.onnx')
    assert set(x.name for x in test.get_inputs())=={'feats','p_len','pitch','pitchf','sid'}
    audio=test.run(['audio'],dict(zip(['feats','p_len','pitch','pitchf','sid'],[x.numpy() for x in args])))[0]
    assert np.isfinite(audio).all() and audio.size>0
    records.append(get_public('wok000/weights_gpl','content-vec/contentvec-f.onnx',MODEL/'contentvec.onnx'))
    records.append(get_public('wok000/weights_gpl','rmvpe/rmvpe_20231006.onnx',MODEL/'rmvpe.onnx'))
    report={'status':'EXPORTED_NOT_YET_SPEECH_TESTED','model':'community VenomMovieV8','exact_voicechange_model_confirmed':False,'author_credit':'Homiebear / @Th4t-Ai-Guy','sources':records,'sr':sr,'synth_sha256':digest(MODEL/'venom.onnx'),'synth_bytes':(MODEL/'venom.onnx').stat().st_size,'no_faiss_index':True,'checkpoint_loading':'weights_only=True','exporter_commit':'7e2ce5c4800010bbc7604968bd29b802534fac05','license_review_for_redistribution':'required'}
    (OUT/'provenance.json').write_text(json.dumps(report,indent=2))
    print(json.dumps(report,indent=2))
def infer():
    report=json.loads((OUT/'provenance.json').read_text())
    sr,x=wavfile.read(OUT/'dry.wav'); assert x.ndim==1
    x=x.astype(np.float32)/(32768 if x.dtype==np.int16 else 1)
    g=math.gcd(sr,16000); x=resample_poly(x,16000//g,sr//g).astype(np.float32)
    assert len(x)>16000 and np.isfinite(x).all()
    pad=8000; padded=np.pad(x,(pad,pad),mode='reflect').astype(np.float32)[None,:]
    hub=session(MODEL/'contentvec.onnx');pitch=session(MODEL/'rmvpe.onnx');synth=session(MODEL/'venom.onnx')
    features=hub.run(['unit12'],{'audio':padded})[0]
    assert features.ndim==3 and features.shape[0]==1 and features.shape[-1]==768
    features=np.repeat(features,2,axis=1).astype(np.float32)
    f0=pitch.run(['pitchf'],{'waveform':padded,'threshold':np.array([.3],np.float32)})[0].reshape(-1).astype(np.float32)
    voiced=f0[(f0>50)&(f0<600)]; assert voiced.size>20
    source_median=float(np.median(voiced))
    st=float(np.clip(12*np.log2(85/source_median),-12,12)); f0*=2**(st/12)
    n=min(features.shape[1],f0.size);f0=f0[:n];features=features[:,:n,:]
    mel=lambda f:1127*np.log1p(f/700)
    q=np.round(np.clip((mel(f0)-mel(50))*254/(mel(1100)-mel(50))+1,1,255)).astype(np.int64)
    audio=synth.run(['audio'],{'feats':features,'p_len':np.array([n],np.int64),'pitch':q[None,:],'pitchf':f0[None,:],'sid':np.array([0],np.int64)})[0].reshape(-1)
    sr=report['sr'];offset=sr//2
    audio=audio[offset:min(len(audio)-offset,offset+round(len(x)*sr/16000))]
    assert np.isfinite(audio).all() and len(audio)>sr and np.sqrt(np.mean(audio**2))>1e-4
    audio=audio*.86/max(float(np.max(np.abs(audio))),1e-6)
    edge=min(sr//100,len(audio)//2);audio[:edge]*=np.linspace(0,1,edge);audio[-edge:]*=np.linspace(1,0,edge)
    wavfile.write(OUT/'venom_rvc.wav',sr,(np.clip(audio,-1,1)*32767).astype(np.int16))
    report.update(status='REAL_RVC_CPU_SPEECH_PASS',test_text='There is something lurking beneath the city. Tonight, it finally wakes.',source_f0_median_hz=source_median,pitch_shift_semitones=st,seconds=len(audio)/sr,converted_wav_sha256=digest(OUT/'venom_rvc.wav'),sample_rate=sr,output_peak=float(np.max(np.abs(audio))),source_audio='fresh Pocket TTS in private build runner')
    (OUT/'provenance.json').write_text(json.dumps(report,indent=2)); print(json.dumps(report,indent=2))
if sys.argv[1]=='acquire':acquire()
elif sys.argv[1]=='infer':infer()
else: raise SystemExit('Unknown command')
