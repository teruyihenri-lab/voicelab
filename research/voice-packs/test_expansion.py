"""Structure/provenance unit checks. No mock voice is accepted as real inference."""
import copy
import hashlib
import json
from pathlib import Path
import tempfile
import unittest
import zipfile
from expand import read_sources, verify_record, digest, HERE

class ManifestAndPackTests(unittest.TestCase):
    def test_pinned_sources(self):
        rows=read_sources(HERE/'expansion-sources.json')
        self.assertEqual(len(rows),13)
        self.assertEqual(len({r['sha256'] for r in rows}),13)
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/'sources.json'
            for change in (
                {'sha256':'bad'}, {'repo':'unknown/owner'}, {'bytes':700000001},
                {'revision':'main'}, {'target':999}, {'filename':'../file.zip'},
                {'id':'../escape'}, {'license':'unknown'}
            ):
                bad=copy.deepcopy(rows);bad[0].update(change);p.write_text(json.dumps(bad))
                with self.assertRaises(ValueError):read_sources(p)
            p.write_text(json.dumps([rows[0],rows[0]]))
            with self.assertRaises(ValueError):read_sources(p)
    def test_structure_only(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d);payload=b'test fixture, not an actual neural model'
            m=dict(schema='hanzi-rvc-v2-f0-768-v1',id='unit-test-voice',title='Unit test',category='Cartoons',
                   model_bytes=len(payload),sha256=hashlib.sha256(payload).hexdigest(),sample_rate=40000,
                   target_pitch_hz=120.0,speaker_id=0,source='test-only',license='test-only')
            props=''.join(f'{k}={v}\n' for k,v in m.items())
            p=root/'test.zip'
            def make(extra=None,model=payload,manifest=props):
                with zipfile.ZipFile(p,'w') as z:
                    z.writestr('voice.properties',manifest);z.writestr('voice.onnx',model)
                    if extra:z.writestr(extra,b'unwanted')
                return dict(status='REAL_RVC_CPU_SPEECH_PASS',source={'id':m['id']},manifest=m,pack_sha256=digest(p))
            r=make();self.assertEqual(verify_record(r,p,root/'accepted'),m)
            with self.assertRaises(ValueError):verify_record(r,p,root/'accepted')
            for kwargs in ({'extra':'../escape'},{'extra':'extra'},{'model':b'0'*len(payload)},{'manifest':props+'id=bad\n'}):
                bad=make(**kwargs)
                with self.assertRaises(ValueError):verify_record(bad,p,root/'rejected')
                self.assertFalse((root/'rejected').exists())
            r=make();r['status']='FAIL'
            with self.assertRaises(ValueError):verify_record(r,p,root/'rejected')
            r=make();r['pack_sha256']='0'*64
            with self.assertRaises(ValueError):verify_record(r,p,root/'rejected')

if __name__=='__main__':unittest.main()
