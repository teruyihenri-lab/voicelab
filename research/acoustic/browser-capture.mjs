// Public, free live effects UI only. Synthetic microphone input; no accounts or paid endpoints.
import {chromium} from 'playwright';
import {mkdir, writeFile, stat} from 'node:fs/promises';
import {join, resolve} from 'node:path';

const [fixture, output, effect='Abyss'] = process.argv.slice(2);
if (!fixture || !output || !/^[A-Za-z][A-Za-z -]{0,40}$/.test(effect)) throw new Error('Usage: browser-capture.mjs input.wav output-dir Effect');
const dir=resolve(output);
await mkdir(dir,{recursive:true});
const result={source:'https://voicechange.io/online-voice-changer',effect,synthetic_microphone:true,account_used:false,status:'STARTING'};
const browser=await chromium.launch({
  headless:true,
  args:['--use-fake-device-for-media-stream','--use-fake-ui-for-media-stream','--use-file-for-fake-audio-capture='+resolve(fixture),'--autoplay-policy=no-user-gesture-required']
});
const context=await browser.newContext({acceptDownloads:true,viewport:{width:1440,height:1100}});
await context.grantPermissions(['microphone'],{origin:'https://voicechange.io'});
// Observe only the recording the test explicitly starts using the site's public UI.
// The page's audio graph and effect implementation are left unchanged.
await context.addInitScript(()=>{
  window.__vlTest={micReady:false,micReadyAt:null,records:[]};
  const media=navigator.mediaDevices;
  if(media && typeof media.getUserMedia==='function'){
    const original=media.getUserMedia.bind(media);
    media.getUserMedia=async (...args)=>{
      const stream=await original(...args);
      if(stream.getAudioTracks().length){
        window.__vlTest.micReady=true;
        window.__vlTest.micReadyAt=performance.now();
      }
      return stream;
    };
  }
  if(typeof MediaRecorder!=='undefined'){
    const start=MediaRecorder.prototype.start;
    MediaRecorder.prototype.start=function(...args){
      const parts=[], entry={startedAt:performance.now(),mime:this.mimeType,done:false};
      window.__vlTest.records.push(entry);
      this.addEventListener('dataavailable',e=>{if(e.data.size)parts.push(e.data)});
      this.addEventListener('stop',async ()=>{
        const blob=new Blob(parts,{type:this.mimeType||parts[0]?.type||'application/octet-stream'});
        const data=new Uint8Array(await blob.arrayBuffer());
        // Keep only small synthetic recordings created in this test session.
        if(data.length>30*1024*1024){entry.error='Recording too large';entry.done=true;return;}
        let binary='';
        for(let i=0;i<data.length;i+=16384)binary+=String.fromCharCode(...data.subarray(i,i+16384));
        entry.base64=btoa(binary);
        entry.bytes=data.length;
        entry.mime=blob.type;
        entry.stoppedAt=performance.now();
        entry.done=true;
      },{once:true});
      return start.apply(this,args);
    };
  }
});
const page=await context.newPage();
const downloads=[];
page.on('download',d=>downloads.push(d));
let offline=false;
async function save(){
  await writeFile(join(dir,'capture-report.json'),JSON.stringify(result,null,2)+'\n');
}
async function diagnostics(stage){
  // Fresh anonymous page with synthetic mic; do not capture browser storage or network headers.
  const buttons=await page.getByRole('button').all();
  const labels=[];
  for(const b of buttons.slice(0,120)){
    if(await b.isVisible().catch(()=>false)){
      const l=await b.evaluate(el=>({text:(el.innerText||'').trim().slice(0,160),aria:el.getAttribute('aria-label'),title:el.getAttribute('title'),disabled:el.disabled||el.getAttribute('aria-disabled')==='true'})).catch(()=>null);
      if(l)labels.push(l);
    }
  }
  await writeFile(join(dir,stage+'-buttons.json'),JSON.stringify(labels,null,2)+'\n');
  console.log('Visible controls',stage,JSON.stringify(labels.map(l=>({name:l.aria||l.text||l.title,disabled:l.disabled}))));
  await page.screenshot({path:join(dir,stage+'.png'),fullPage:false}).catch(()=>{});
}
async function unique(loc){
  const found=[];
  for(const candidate of await loc.all()){
    if(await candidate.isVisible().catch(()=>false) && await candidate.isEnabled().catch(()=>false))found.push(candidate);
  }
  return found.length===1?found[0]:null;
}
async function click(name,patterns,allowExactText=false){
  const deadline=Date.now()+15000;
  while(Date.now()<deadline){
    for(const pattern of patterns){
      const button=await unique(page.getByRole('button',{name:pattern}));
      if(button){await button.scrollIntoViewIfNeeded();await button.click();return;}
    }
    if(allowExactText){
      const label=await unique(page.getByText(name,{exact:true}));
      if(label){await label.scrollIntoViewIfNeeded();await label.click();return;}
    }
    await page.waitForTimeout(300);
  }
  throw new Error('Visible control missing or ambiguous: '+name);
}
try{
  await page.goto(result.source,{waitUntil:'domcontentloaded',timeout:45000});
  await page.waitForTimeout(1500);
  await diagnostics('initial');
  const exact=new RegExp('^'+effect+'(?: voice| effect)?$','i');
  // Abyss belongs to the publicly exposed Pitch category. Use the existing selection UI.
  if(!(await unique(page.getByRole('button',{name:exact}))) && !(await unique(page.getByText(effect,{exact:true})))){
    await click('Pitch',[/^Pitch$/i],true);
  }
  await click(effect,[exact],true);
  await diagnostics('effect-selected');
  result.selection_text_verified=true;
  const micAlready=await page.evaluate(()=>window.__vlTest.micReady);
  if(!micAlready){
    await click('microphone',[
      /^Turn microphone on$/i,
      /^(?:start|turn on|enable|activate|open|tap|use|allow|try).{0,30}(?:mic|microphone)(?:\b.*)?$/i,
      /^(?:mic|microphone)(?: on| off| start| enable)?$/i,
      /^start(?: listening| voice changer| live effect)?$/i,
      /^tap to talk$/i
    ],false);
  }
  await page.waitForFunction(()=>window.__vlTest.micReady,{},{timeout:20000});
  await page.waitForTimeout(1200);
  await diagnostics('mic-ready');
  // Assets were loaded normally. Verify actual live processing with browser networking disabled.
  await context.setOffline(true);
  offline=true;
  result.network_disabled_during_capture=true;
  await click('Record a clip',[/^record a clip$/i,/^start recording$/i,/^record$/i],true);
  await page.waitForTimeout(11000);
  const completed=await page.evaluate(()=>window.__vlTest.records.some(r=>r.done&&r.bytes>0));
  if(!completed && downloads.length===0){
    await click('Stop recording',[/^stop recording(?:.*)?$/i,/^stop clip$/i,/^finish recording$/i,/^stop$/i],true);
  }
  // Prefer the actual recording produced by the page. Some versions expose a normal download button.
  let recording=null;
  for(let i=0;i<30;i++){
    recording=await page.evaluate(()=>window.__vlTest.records.find(r=>r.done&&r.bytes>0)||null);
    if(recording||downloads.length)break;
    await page.waitForTimeout(300);
  }
  if(!recording && !downloads.length){
    const button=await unique(page.getByRole('button',{name:/^download(?: clip| recording| audio)?$/i}));
    const link=await unique(page.getByRole('link',{name:/^download(?: clip| recording| audio)?$/i}));
    if(button)await button.click();else if(link)await link.click();
    for(let i=0;i<20&&!downloads.length;i++)await page.waitForTimeout(300);
  }
  const target=join(dir,'reference-recording.bin');
  if(recording){
    await writeFile(target,Buffer.from(recording.base64,'base64'));
    result.recording={method:'public record clip UI',mime:recording.mime,bytes:recording.bytes,elapsed_ms:recording.stoppedAt-recording.startedAt};
  }else if(downloads.length===1){
    await downloads[0].saveAs(target);
    result.recording={method:'public clip download',bytes:(await stat(target)).size};
  }else throw new Error('No unique completed public audio recording');
  if((await stat(target)).size<1000)throw new Error('Recording is empty or too small');
  const timing=await page.evaluate(()=>({micReadyAt:window.__vlTest.micReadyAt,recordStartedAt:window.__vlTest.records[0]?.startedAt??null}));
  result.timing=timing;
  result.status='REFERENCE_CAPTURED_DECODE_PENDING';
  await diagnostics('recording-complete');
}catch(error){
  result.status='FAILED';
  result.error=String(error?.message||error).slice(0,300);
  await diagnostics('failure').catch(()=>{});
  process.exitCode=1;
}finally{
  result.offline=offline;
  await save();
  console.log(result.status,result.error||'',JSON.stringify(result.recording||{}));
  await browser.close();
}
