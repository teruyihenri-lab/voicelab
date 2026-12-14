"""Evaluate explicitly chosen alternative RVC v2 archives, with pinned public metadata."""
import argparse
import json
import re
import urllib.request
from pathlib import Path
import expand

ORIGINAL = [
  {
    "id": "squidward-community",
    "title": "Squidward (community)",
    "category": "Cartoons",
    "repo": "quichequill/RVC-V2_Models",
    "revision": "5ca0d0c2bc2069ef1120f09c311accebeaf83709",
    "filename": "Squidward Tentacles.zip",
    "sha256": "3456530977d4da01078304ebbd895d41243f14728384b89e5c7b569efcf127a9",
    "bytes": 185181169,
    "license": "openrail; private evaluation, original rights review required",
    "target": 125,
    "reference_url": "https://voicechange.io/voice-changer-for-squidward",
    "reference_variant_note": "Same named fictional character; exact checkpoint and site performer/version unverified."
  },
  {
    "id": "johnny-bravo-community",
    "title": "Johnny Bravo (community)",
    "category": "Cartoons",
    "repo": "TalkTalkAI/RVC",
    "revision": "bb6a7f20d5a4e059394ad8cc0134589e551403c7",
    "filename": "Johnny Bravo Season  - Weights Model_20261009_230844.zip",
    "sha256": "a686f19093cd83712c41163bf9e6e58e1ad80d36a791575b3e34fb242bda3754",
    "bytes": 136251408,
    "license": "mit; private evaluation, original rights review required",
    "target": 120,
    "reference_url": "https://voicechange.io/voice-changer-for-johnny-bravo",
    "reference_variant_note": "Same named fictional character; exact checkpoint and site performer/version unverified."
  }
]
CANDIDATES = {
    'squidward-community': [
        ('quichequill/RVC-V2_Models','c18737b660a5a615bc91cfe1cb851fe359376a55','Squidward Tentacles.zip','98d4ec6e1b79f55e3e9f96cb10a33163734252986cc79cd875471475c550adcd',69842479),
        ('ThatBlondeGuy/Squidward-300EP',None,'Squidward.zip',None,None),
    ],
    'johnny-bravo-community': [
        ('Coolwowsocoolwow/Johnny_Bravo',None,'Johnny_Bravo_v2.zip',None,None),
    ],
}
ALLOWED = {'openrail','mit','apache-2.0','cc-by-4.0','cc-by-nc-4.0'}
def pin(original, option):
    repo, revision, filename, expected_hash, expected_size = option
    url = 'https://huggingface.co/api/models/'+repo
    if revision: url += '/revision/'+revision
    with urllib.request.urlopen(url+'?blobs=true', timeout=35) as response:
        metadata = json.load(response)
    if metadata.get('private') or metadata.get('gated'):
        raise ValueError('Source is private or gated')
    rev = metadata.get('sha','')
    expand.require(re.fullmatch(r'[0-9a-f]{40}',rev) and (revision is None or rev==revision),'No exact public commit')
    license_id = (metadata.get('cardData') or {}).get('license')
    expand.require(isinstance(license_id,str) and license_id in ALLOWED,'Missing or unsupported repository license')
    files = [f for f in metadata.get('siblings',[]) if f.get('rfilename')==filename]
    expand.require(len(files)==1,'Archive unavailable')
    info=files[0].get('lfs') or {}
    digest=info.get('sha256',''); size=info.get('size')
    expand.require(re.fullmatch(r'[0-9a-f]{64}',digest) and type(size)==int,'No verified LFS digest/size')
    expand.require((expected_hash is None or digest==expected_hash) and (expected_size is None or size==expected_size),'Pinned source changed')
    expand.require(digest!=original['sha256'],'Previously incompatible archive')
    expand.REPOS[repo]=license_id
    row=dict(original,repo=repo,revision=rev,filename=filename,sha256=digest,bytes=size,license=license_id+'; private evaluation, original rights review required')
    return row

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('fixtures',nargs=3,type=Path)
    args=parser.parse_args()
    rows=[]; attempts=[]
    for original in ORIGINAL:
        for option in CANDIDATES[original['id']]:
            try:
                row=pin(original,option)
                attempts.append({'id':original['id'],'repo':option[0],'status':'PINNED','sha256':row['sha256']})
                rows.append(row); break
            except Exception as exc:
                attempts.append({'id':original['id'],'repo':option[0],'status':'BLOCKED','error':str(exc)[:500]})
    expand.write_json(expand.EVIDENCE/'alternative-source-attempts.json',attempts)
    print(json.dumps(attempts),flush=True)
    expand.require(rows,'No eligible alternative sources')
    args.sources=expand.EVIDENCE/'alternative-pinned-sources.json'
    expand.write_json(args.sources,rows)
    expand.run(args)
if __name__=='__main__': main()
