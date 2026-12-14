import ctypes as C,time,json,sys
from pathlib import Path
import numpy as np
import soundfile as sf
import phonemizer,espeakng_loader
from phonemizer.backend.espeak.wrapper import EspeakWrapper

lib=C.CDLL(str(Path(__import__('os').environ['KOKORO_RUNTIME'])/'onnxruntime/capi/libonnxruntime.so.1.32.0'))
lib.OrtGetApiBase.restype=C.c_void_p
base=lib.OrtGetApiBase()
get_api=C.CFUNCTYPE(C.c_void_p,C.c_uint32)(C.cast(base,C.POINTER(C.c_void_p))[0])
api_addr=get_api(23)
api_table=C.cast(api_addr,C.POINTER(C.c_void_p))
def F(idx,ret,*args): return C.CFUNCTYPE(ret,*args)(api_table[idx])
msg_fn=F(2,C.c_char_p,C.c_void_p)
def check(status):
 if status:raise RuntimeError('ONNX Runtime: '+str(msg_fn(status)))

create_env=F(3,C.c_void_p,C.c_int,C.c_char_p,C.POINTER(C.c_void_p))
create_opts=F(10,C.c_void_p,C.POINTER(C.c_void_p))
create_session=F(7,C.c_void_p,C.c_void_p,C.c_char_p,C.c_void_p,C.POINTER(C.c_void_p))
set_threads=F(24,C.c_void_p,C.c_void_p,C.c_int)
create_cpu_memory_info=F(69,C.c_void_p,C.c_int,C.c_int,C.POINTER(C.c_void_p))
create_tensor=F(49,C.c_void_p,C.c_void_p,C.c_void_p,C.c_size_t,C.POINTER(C.c_int64),C.c_size_t,C.c_int,C.POINTER(C.c_void_p))
run=F(9,C.c_void_p,C.c_void_p,C.c_void_p,C.POINTER(C.c_char_p),C.POINTER(C.c_void_p),C.c_size_t,C.POINTER(C.c_char_p),C.c_size_t,C.POINTER(C.c_void_p))
get_shape=F(65,C.c_void_p,C.c_void_p,C.POINTER(C.c_void_p))
get_dim_count=F(61,C.c_void_p,C.c_void_p,C.POINTER(C.c_size_t))
get_dims=F(62,C.c_void_p,C.c_void_p,C.POINTER(C.c_int64),C.c_size_t)
get_type=F(60,C.c_void_p,C.c_void_p,C.POINTER(C.c_int))
get_array=F(51,C.c_void_p,C.c_void_p,C.POINTER(C.c_void_p))

t=time.time()
env=C.c_void_p(); opts=C.c_void_p();session=C.c_void_p()
check(create_env(3,b'kokoro_direct_capi',C.byref(env)))
check(create_opts(C.byref(opts)))
check(set_threads(opts,2))
check(create_session(env,str(Path(__import__('os').environ['KOKORO_MODELS'])/'kokoro-v1.0.onnx').encode(),opts,C.byref(session)))
print('Model loaded in',round(time.time()-t,2),'seconds',flush=True)

EspeakWrapper.set_library(espeakng_loader.get_library_path())
EspeakWrapper.set_data_path(espeakng_loader.get_data_path())
project=json.loads(Path(sys.argv[1]).read_text()); out=Path(sys.argv[2]); out.mkdir(parents=True,exist_ok=True); start_scene=int(sys.argv[3]) if len(sys.argv)>3 else 1; report=json.loads((out/'report.json').read_text())[:start_scene-1] if start_scene>1 else []
for i,scene in enumerate(project['scenes'],1):
    if i<start_scene: continue
    text=scene['narration']
    voice=scene.get('voice',project.get('voice','af_heart'))
    vocab=json.loads(Path(str(Path(__import__('os').environ['KOKORO_RUNTIME'])/'kokoro_onnx/config.json')).read_text())['vocab']
    phonemes=phonemizer.phonemize(text,language='en-us',preserve_punctuation=True,with_stress=True)
    phonemes=''.join(c for c in phonemes if c in vocab).strip()
    tokens=[vocab[c] for c in phonemes]
    print('phonemes:',phonemes,'token_count',len(tokens),flush=True)
    if not tokens or len(tokens)>450:raise RuntimeError('Text token count invalid')
    voices=np.load(str(Path(__import__('os').environ['KOKORO_MODELS'])/'voices-v1.0.bin'))
    style=voices[voice][min(len(tokens),len(voices[voice]))-1].astype(np.float32)
    values=[np.asarray([[0,*tokens,0]],dtype=np.int64),np.asarray(style,dtype=np.float32),np.asarray([scene.get('speed',1.0)],dtype=np.float32)]
    print('shapes',[(a.shape,str(a.dtype)) for a in values],flush=True)
    mem=C.c_void_p();check(create_cpu_memory_info(1,0,C.byref(mem)))
    handles=[]
    for arr in values:
     shp=(C.c_int64*arr.ndim)(*arr.shape)
     val=C.c_void_p()
     typ=7 if arr.dtype==np.int64 else 1
     check(create_tensor(mem,C.c_void_p(arr.ctypes.data),arr.nbytes,shp,arr.ndim,typ,C.byref(val)))
     handles.append(val)
    inputs=(C.c_void_p*3)(*(v.value for v in handles))
    names=(C.c_char_p*3)(b'tokens',b'style',b'speed')
    outnames=(C.c_char_p*1)(b'audio')
    outputs=(C.c_void_p*1)(None)
    print('ONNX run starting',flush=True)
    t=time.time()
    check(run(session,None,names,inputs,3,outnames,1,outputs))
    print('ONNX run finished seconds',round(time.time()-t,2),flush=True)
    shp=C.c_void_p();check(get_shape(outputs[0],C.byref(shp)))
    ndim=C.c_size_t();check(get_dim_count(shp,C.byref(ndim)))
    dims=(C.c_int64*ndim.value)();check(get_dims(shp,dims,ndim.value))
    elem=C.c_int();check(get_type(shp,C.byref(elem)))
    shape=tuple(int(x) for x in dims)
    print('output',shape,'type',elem.value,flush=True)
    assert elem.value==1,elem.value
    ptr=C.c_void_p();check(get_array(outputs[0],C.byref(ptr)))
    n=int(np.prod(shape))
    output=np.ctypeslib.as_array((C.c_float*n).from_address(ptr.value)).copy()
    print('samples',len(output),'RMS',float(np.sqrt(np.mean(output**2))),'peak',float(np.max(np.abs(output))),'seconds',round(len(output)/24000,2),flush=True)
    assert np.isfinite(output).all() and len(output)>12000 and float(np.sqrt(np.mean(output**2)))>0.005
    sf.write(str(out/f'{i:02d}.wav'),output*min(1.0,0.95/float(np.max(np.abs(output)))),24000)
    report.append({'scene':i,'text':text,'voice':voice,'duration':len(output)/24000,'rms':float(np.sqrt(np.mean(output**2)))})
    (out/'report.json').write_text(json.dumps(report,indent=2))
