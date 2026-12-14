import datetime as dt
import os
from pathlib import Path
import re
import sys

IDS=("kokoro","sq","pocket","contentvec","rmvpe","venom","coldmix")
ROOT="https://github.com/teruyihenri-lab/voicelab/actions/runs/"
def link(artifact):
    assert artifact.isdecimal() and int(artifact)>0
    run=os.environ["GITHUB_RUN_ID"];assert run.isdecimal()
    return f"{ROOT}{run}/artifacts/{artifact}"
def expiry():
    return (dt.datetime.now(dt.timezone.utc)+dt.timedelta(days=6)).strftime("%Y-%m-%dT%H:%M:%SZ")
def catalogue(paths,out):
    all_rows={}
    for path in paths:
        lines=Path(path).read_text(encoding="utf-8").splitlines()
        assert lines[0]=="HANZI_VOICE_CATALOG_V1"
        for line in lines[1:]:
            f=line.split("\t")
            assert len(f)==7 and re.fullmatch(r"[a-z0-9][a-z0-9_-]{0,63}",f[0]) and f[0] not in all_rows
            assert re.fullmatch(r"[0-9a-f]{64}",f[4]) and re.fullmatch(re.escape(ROOT)+r"[0-9]+/artifacts/[0-9]+",f[5])
            all_rows[f[0]]=line
    assert len(all_rows)==17,len(all_rows)
    Path(out).write_text("HANZI_VOICE_CATALOG_V1\n"+"\n".join(all_rows.values())+"\n",encoding="utf-8")
if __name__=="__main__":
    mode=sys.argv[1]
    if mode=="components":
        args=sys.argv[2:];assert len(args)==8
        lines=[f"{id}\t{link(a)}\t{expiry()}" for id,a in zip(IDS,args[1:])]
        Path(args[0]).write_text("\n".join(lines)+"\n")
    elif mode=="engine":
        Path(sys.argv[2]).write_text(f"engine\t{link(sys.argv[3])}\t{expiry()}\n")
    elif mode=="catalogue":
        catalogue(sys.argv[3:],sys.argv[2])
    else: raise SystemExit("unknown mode")
