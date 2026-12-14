"""Private RVC expansion: pinned source weights, multiple CPU speech tests,
individual pack publication. No provider API or original-equivalence claim.
"""
import argparse
import datetime as dt
import hashlib
import json
import math
import os
from pathlib import Path
import re
import shutil
import sys
import tempfile
import zipfile

HERE = Path(__file__).resolve().parent
EVIDENCE = Path('expansion-evidence')
PUBLISHED = Path('individual-packs')
MAX_MODEL = 512 * 1024 * 1024
MAX_SOURCE = 700_000_000
HEX = re.compile(r'[0-9a-f]{64}')
IDS = re.compile(r'[a-z0-9][a-z0-9-]{2,63}')
REPOS = {'quichequill/RVC-V2_Models': 'openrail', 'TalkTalkAI/RVC': 'mit'}


def require(ok, message):
    if not ok:
        raise ValueError(message)


def digest(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f, 'sha256').hexdigest()


def write_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False)+'\n', encoding='utf-8')


def read_sources(path):
    rows = json.loads(path.read_text(encoding='utf-8'))
    require(isinstance(rows, list) and 0 < len(rows) <= 32, 'Expected 1-32 explicitly selected candidates')
    seen, hashes = set(), set()
    for r in rows:
        ident = r['id']
        require(IDS.fullmatch(ident) and ident not in seen and ident != 'venom', 'Invalid or duplicate ID')
        require(HEX.fullmatch(r['sha256']) and r['sha256'] not in hashes, 'Invalid or duplicate source digest')
        require(r['repo'] in REPOS and r['license'].startswith(REPOS[r['repo']]+'; private evaluation'), 'Unreviewed source/license')
        require(re.fullmatch(r'[0-9a-f]{40}', r['revision']), 'Missing immutable revision')
        require(1_000_000 < r['bytes'] <= MAX_SOURCE and isinstance(r['bytes'], int), 'Source size exceeds bound')
        name = r['filename']
        require(name.lower().endswith('.zip') and all(x not in ('', '.', '..') for x in name.split('/')) and '\\' not in name, 'Unsafe archive path')
        require(40 <= r['target'] <= 450 and r['category'] in ('Cartoons', 'Anime', 'Games', 'Movies & TV'), 'Invalid category or pitch')
        require(0 < len(r['title']) <= 96 and all(ord(c) >= 32 and ord(c) != 127 for c in r['title']), 'Invalid title')
        require(r['reference_url'].startswith('https://voicechange.io/voice-changer-for-'), 'Missing reference identity')
        seen.add(ident); hashes.add(r['sha256'])
    return rows


def verify_record(record, archive, dest):
    require(record['status'] == 'REAL_RVC_CPU_SPEECH_PASS', 'Model did not pass first CPU test')
    m = record['manifest']; ident = m['id']
    require(IDS.fullmatch(ident) and ident == record['source']['id'], 'Invalid identity')
    require(HEX.fullmatch(m['sha256']) and 0 < m['model_bytes'] <= MAX_MODEL, 'Invalid model digest or size')
    require(digest(archive) == record['pack_sha256'], 'Archive hash mismatch')
    require(not dest.exists(), 'Refusing to overwrite an existing pack')
    dest.parent.mkdir(parents=True, exist_ok=True)
    temp = Path(tempfile.mkdtemp(prefix='.verify-', dir=dest.parent))
    try:
        with zipfile.ZipFile(archive) as z:
            require(sorted(z.namelist()) == ['voice.onnx', 'voice.properties'], 'Unexpected ZIP entries')
            info = z.getinfo('voice.properties'); model = z.getinfo('voice.onnx')
            require(0 < info.file_size <= 16384 and model.file_size == m['model_bytes'], 'Wrong archive sizes')
            raw = z.read(info); props = {}
            for line in raw.decode('utf-8').splitlines():
                k, v = line.split('=', 1)
                require(k not in props, 'Duplicate manifest property'); props[k] = v
            require(set(props) == set(m), 'Unexpected manifest fields')
            for k, v in m.items():
                if k in ('model_bytes', 'sample_rate', 'speaker_id'): actual = int(props[k])
                elif k == 'target_pitch_hz': actual = float(props[k])
                else: actual = props[k]
                require(actual == v, 'Manifest differs: '+k)
            require(props['schema'] == 'hanzi-rvc-v2-f0-768-v1', 'Unsupported pack schema')
            (temp/'voice.properties').write_bytes(raw)
            with z.open(model) as src, (temp/'voice.onnx').open('wb') as out:
                shutil.copyfileobj(src, out, 1024*1024)
        require(digest(temp/'voice.onnx') == m['sha256'], 'Synthesizer digest mismatch')
        temp.rename(dest)
    finally:
        if temp.exists(): shutil.rmtree(temp)
    return m


def independent_fixtures(paths, work, export):
    import numpy as np
    from scipy.io import wavfile
    from scipy.signal import resample_poly
    hub = export.session(work/'contentvec.onnx'); rmvpe = export.session(work/'rmvpe.onnx')
    out = []
    for path in paths:
        sr, raw = wavfile.read(path)
        require(raw.ndim == 1 and raw.dtype == np.int16 and 16000 <= sr <= 48000, 'Expected mono PCM16 fixture')
        g = math.gcd(sr,16000); x = resample_poly(raw.astype(np.float32)/32768,16000//g,sr//g).astype(np.float32)
        require(16000 < len(x) <= 16000*30 and np.isfinite(x).all(), 'Bad fixture')
        padded = np.pad(x,(8000,8000),mode='reflect').astype(np.float32)[None,:]
        f = np.repeat(hub.run(['unit12'],{'audio':padded})[0],2,axis=1).astype(np.float32)
        pitch = rmvpe.run(['pitchf'],{'waveform':padded,'threshold':np.array([.3],np.float32)})[0].reshape(-1).astype(np.float32)
        require(f.ndim==3 and f.shape[0]==1 and f.shape[-1]==768 and np.isfinite(f).all() and np.isfinite(pitch).all(), 'Invalid features')
        require(np.count_nonzero((pitch>50)&(pitch<600))>20, 'Insufficient voiced input')
        out.append((path.name,x,f,pitch))
    return out


def test_model(model, m, fixtures, export):
    import numpy as np
    from scipy.io import wavfile
    synth=export.session(model)
    require({t.name for t in synth.get_inputs()}=={'feats','p_len','pitch','pitchf','sid'}, 'Unsupported graph inputs')
    records=[]; rate=m['sample_rate']; target=m['target_pitch_hz']
    for name,x,features,pitch in fixtures:
        n=min(features.shape[1],pitch.size)
        voiced=pitch[(pitch>50)&(pitch<600)]
        gap=float(12*np.log2(target/np.median(voiced)))
        st=0.0 if abs(gap)<4.0-1e-10 else float(np.clip(gap,-12,12))
        f0=pitch[:n].copy()*2**(st/12)
        mel=lambda f:1127*np.log1p(f/700)
        coarse=np.round(np.clip((mel(f0)-mel(50))*254/(mel(1100)-mel(50))+1,1,255)).astype(np.int64)
        y=synth.run(['audio'],{'feats':features[:,:n,:],'p_len':np.array([n],np.int64),'pitch':coarse[None,:],'pitchf':f0.astype(np.float32)[None,:],'sid':np.array([m['speaker_id']],np.int64)})[0].reshape(-1)
        expected=round(len(x)*rate/16000); offset=rate//2
        y=y[offset:min(len(y)-offset,offset+expected)]
        require(len(y)>=expected*.90 and np.isfinite(y).all(), 'Duration or finite-sample test failed')
        rms=float(np.sqrt(np.mean(y.astype(np.float64)**2))); peak=float(np.max(np.abs(y)))
        require(rms>1e-4 and peak>1e-3, 'Silent output')
        preview=EVIDENCE/'previews'/(m['id']+'-'+Path(name).stem+'.wav');preview.parent.mkdir(parents=True,exist_ok=True)
        out=(np.clip(y*.86/max(peak,1e-6),-1,1)*32767).astype(np.int16)
        wavfile.write(preview,rate,out)
        records.append(dict(fixture=name,seconds=len(y)/rate,rms=rms,peak=peak,auto_pitch_semitones=st,preview_sha256=digest(preview),status='SIGNAL_PASS'))
    return records


def run(args):
    rows=read_sources(args.sources); EVIDENCE.mkdir(exist_ok=True)
    require(len(args.fixtures)==3 and all(p.is_file() for p in args.fixtures), 'Three real speech fixtures required')
    require(not Path('verified-packs/voice-pack-audit.json').exists(), 'Use a fresh evaluation directory')
    import export
    export.CANDIDATES=rows
    sys.argv=[str(HERE/'export.py'),str(args.fixtures[0])]
    try: export.main()
    except AssertionError:
        # The existing exporter raises after processing all candidates if any fails.
        require(Path('verified-packs/voice-pack-audit.json').is_file(), 'Exporter stopped before audit')
    source_audit=json.loads(Path('verified-packs/voice-pack-audit.json').read_text())
    require(len(source_audit)==len(rows) and {r['source']['id'] for r in source_audit}=={r['id'] for r in rows}, 'Incomplete export audit')
    fixtures=independent_fixtures(args.fixtures[1:],Path('pack-work'),export)
    report=[]; seen=set()
    for row in source_audit:
        ident=row['source']['id']; result=dict(id=ident,source=row['source'],site_equivalence=False,android_tested=False,redistribution_cleared=False)
        try:
            require(row['status']=='REAL_RVC_CPU_SPEECH_PASS', row.get('error','First CPU test failed'))
            require(row['manifest']['sha256'] not in seen, 'Duplicate synthesizer digest')
            require(row['source']==next(c for c in rows if c['id']==ident), 'Source provenance differs')
            model=Path('pack-work')/(ident+'.onnx');require(digest(model)==row['manifest']['sha256'],'Wrong exported model')
            result['independent_tests']=test_model(model,row['manifest'],fixtures,export)
            result['manifest']=verify_record(row,Path('verified-packs')/(ident+'.zip'),PUBLISHED/ident)
            seen.add(result['manifest']['sha256']);result['status']='THREE_FIXTURE_CPU_PASS'
        except Exception as exc:
            result.update(status='BLOCKED',error=str(exc)[:500])
        report.append(result);write_json(EVIDENCE/'report.json',report)
        print(ident,result['status'],result.get('error',''),flush=True)
    passed=sum(r['status']=='THREE_FIXTURE_CPU_PASS' for r in report)
    print('EXPANSION RESULTS',passed,'/',len(report),'CPU candidates; no exact-match/device claim',flush=True)
    require(passed>0,'No model passed all tests')


def catalogue(args):
    rows=json.loads((EVIDENCE/'report.json').read_text()); by_id={r['id']:r for r in rows if r['status']=='THREE_FIXTURE_CPU_PASS'}
    links={}
    for item in args.artifact:
        ident,artifact=item.split('=',1)
        if not artifact: continue
        require(ident in by_id and ident not in links and artifact.isdecimal() and int(artifact)>0,'Unverified artifact ID')
        links[ident]=artifact
    require(links and set(links)==set(by_id),'Missing individual artifact upload')
    expiry=(dt.datetime.now(dt.timezone.utc)+dt.timedelta(days=6)).strftime('%Y-%m-%dT%H:%M:%SZ')
    lines=['HANZI_VOICE_CATALOG_V1']
    for ident,aid in sorted(links.items()):
        m=by_id[ident]['manifest'];url=f"{os.environ['GITHUB_SERVER_URL']}/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{os.environ['GITHUB_RUN_ID']}/artifacts/{aid}"
        fields=[ident,m['category'],m['title'],str(m['model_bytes']),m['sha256'],url,expiry]
        require(all(not any(c in f for c in '\r\n\t') for f in fields),'Invalid catalogue field')
        lines.append('\t'.join(fields))
    Path('catalogue-expansion').mkdir(exist_ok=True)
    Path('catalogue-expansion/voice-catalog.tsv').write_text('\n'.join(lines)+'\n',encoding='utf-8')
    print('CATALOGUE EXPANSION',len(links),'individual CPU-tested links')


if __name__=='__main__':
    p=argparse.ArgumentParser();sub=p.add_subparsers(dest='command',required=True)
    r=sub.add_parser('run');r.add_argument('fixtures',nargs=3,type=Path);r.add_argument('--sources',type=Path,default=HERE/'expansion-sources.json')
    c=sub.add_parser('catalogue');c.add_argument('artifact',nargs='+')
    a=p.parse_args();run(a) if a.command=='run' else catalogue(a)
