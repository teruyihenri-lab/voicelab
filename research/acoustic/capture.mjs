// Uses the MIT official VoiceChange local API client from the pinned upstream revision.
// No remote API, no premium access, no downloading a locked or missing voice.
import { readFile, readdir, mkdir, writeFile } from 'node:fs/promises'
import { join } from 'node:path'
import { createHash } from 'node:crypto'
import { command, convert } from './official-client.mjs'

const [input, local, output] = process.argv.slice(2)
const bytes = await readFile(input)
if (bytes.length % 4) throw Error('Invalid float32 fixture')
const samples = new Float32Array(bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset+bytes.byteLength))
const rate = 24000
const digest = x => createHash('sha256').update(x).digest('hex')
const slug = v => String(v ?? '').toLowerCase().replace(/[^a-z0-9]+/g,'-').replace(/^-|-$/g,'').replace(/-effect$/,'')
const available = new Set((await readdir(local)).filter(x=>x.endsWith('.f32')).map(x=>x.slice(0,-4)))
await mkdir(output,{recursive:true})
const report = {source:'Official VoiceChange desktop 0.1.56, documented localhost API',input_sha256:digest(bytes),rate,records:[],not_available:[],scope:'Downloaded unlocked voices only; no website equivalence asserted'}
async function save(){await writeFile(join(output,'capture-report.json'),JSON.stringify(report,null,2)+'\n')}
try {
  const {voices} = await command('voice.list')
  if(!Array.isArray(voices)) throw Error('Invalid voice.list response')
  const candidates = [...available].sort((a,b)=>a==='abyss'?-1:b==='abyss'?1:a.localeCompare(b))
  for(const name of candidates){
    const matches=voices.filter(v=>slug(v.name)===name||slug(v.id)===name)
    if(matches.length!==1||matches[0].locked!==false||matches[0].downloaded!==true){
      report.not_available.push({profile:name,reason:'Not uniquely listed, locked, or not downloaded'});continue
    }
    const v=matches[0]
    let timer
    try {
      const result=await Promise.race([convert(samples,rate,v.id),new Promise((_,reject)=>{timer=setTimeout(()=>reject(Object.assign(Error('Timeout'),{code:'capture_timeout'})),45000)})])
      if(result.length<samples.length*.90||result.length>samples.length*1.1||!result.every(Number.isFinite)||!result.some(x=>Math.abs(x)>.001))throw Object.assign(Error('Invalid audio'),{code:'invalid_audio'})
      const raw=Buffer.from(result.buffer,result.byteOffset,result.byteLength)
      await writeFile(join(output,name+'.f32'),raw)
      report.records.push({profile:name,id:v.id,status:'ORIGINAL_DESKTOP_CAPTURED',samples:result.length,sha256:digest(raw)})
      console.log('Captured original desktop reference:',name)
    } catch(e) {
      // Do not log errors containing the WebSocket URL or token.
      report.records.push({profile:name,status:'FAILED',code:typeof e.code==='string'&&/^[a-z_]+$/.test(e.code)?e.code:'capture_failed'})
      if(e.code==='capture_timeout'){await save();process.exit(1)}
    } finally {clearTimeout(timer)}
    await save()
  }
  await save()
  if(!report.records.some(r=>r.profile==='abyss'&&r.status==='ORIGINAL_DESKTOP_CAPTURED')) process.exitCode=1
} catch {
  report.error='Local API unavailable or invalid response';await save();process.exitCode=1
}
