package com.hanzi.voicelab

import android.content.Context
import com.hanzi.voicelab.core.*
import java.io.File
import java.io.InputStream
import java.net.URI
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean

object ModelStore {
    val titles=linkedMapOf("kokoro" to "Kokoro · 28 zëra anglisht","sq" to "Piper Edon · shqip","pocket" to "Pocket TTS · 3 referenca","contentvec" to "ContentVec · RVC","rmvpe" to "RMVPE · RVC","venom" to "Venom · RVC","coldmix" to "Cold Voice Mix")
    data class Download(val url:String,val expiry:Instant){fun available()=Instant.now().isBefore(expiry)}
    fun root(context:Context)=File(context.filesDir,"model-components")
    fun manifest(context:Context)=context.assets.open("components.sha256").use{ComponentManifest.read(it)}
    fun languageComponent(lang:Language)=when(lang){Language.POCKET->"pocket";Language.EN->"kokoro";Language.SQ->"sq"}
    fun ready(context:Context,id:String)=ModelComponents.ready(root(context),manifest(context),id)
    fun ensure(context:Context,lang:Language,cancel:AtomicBoolean,progress:(String)->Unit)=ensureFolder(context,languageComponent(lang),cancel,progress)
    fun ensureFolder(context:Context,folder:String,cancel:AtomicBoolean,progress:(String)->Unit):File{
        check(!cancel.get()){"U anulua."};progress("Po kontrolloj "+(titles[folder]?:folder))
        return ModelComponents.requireInstalled(root(context),manifest(context),folder)
    }
    fun requirements(plan:ScriptPlan,strength:Double,referenceMix:Boolean,voiceOnly:Boolean):Set<String> = buildSet {
        add(languageComponent(plan.language));if(referenceMix&&!voiceOnly)add("coldmix")
        if(strength>0.0&&plan.segments.any{it.voicePackId!=null||it.character==CharacterVoice.VENOM_RVC}){add("contentvec");add("rmvpe")}
        if(strength>0.0&&plan.segments.any{it.voicePackId==null&&it.character==CharacterVoice.VENOM_RVC})add("venom")
    }
    private fun readLinks(input:InputStream):Map<String,Download>{
        val raw=input.use{src->val out=java.io.ByteArrayOutputStream();val b=ByteArray(4096);while(true){val n=src.read(b);if(n<0)break;require(out.size()+n<=32768){"Component link file too large"};out.write(b,0,n)};out.toByteArray()}
        val text=Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(raw)).toString()
        val rows=linkedMapOf<String,Download>()
        for(line in text.lineSequence().filter{it.isNotBlank()}){
            val f=line.split('\t');require(f.size==3&&f[0] in (ModelComponents.ids+"engine")&&f[0] !in rows){"Invalid component link"}
            val u=URI(f[1]);require(u.scheme=="https"&&u.host=="github.com"&&u.rawUserInfo==null&&u.port==-1&&u.rawQuery==null&&u.rawFragment==null&&u.path.matches(Regex("/teruyihenri-lab/voicelab/actions/runs/[0-9]+/artifacts/[0-9]+"))){"Untrusted download host/path"}
            rows[f[0]]=Download(f[1],Instant.parse(f[2]))
        }
        require(rows.isNotEmpty())
        return rows
    }
    private fun linkStore(context:Context)=android.util.AtomicFile(File(context.filesDir,"component-links.tsv"))
    fun downloads(context:Context):Map<String,Download>{
        val rows=linkedMapOf<String,Download>()
        for(name in listOf("component-downloads.tsv","engine-download.tsv")){
            val builtIn=runCatching{context.assets.open(name).use{readLinks(it)}}.getOrDefault(emptyMap())
            rows.putAll(builtIn)
        }
        val refresh=runCatching{linkStore(context).openRead().use{readLinks(it)}}.getOrDefault(emptyMap())
        for((id,link) in refresh) if(id!="engine" && (rows[id]==null || link.expiry>rows.getValue(id).expiry))rows[id]=link
        return rows
    }
    /** Data URLs only; refreshed links never modify the pinned component manifest or engine signer. */
    fun refreshLinks(context:Context,input:InputStream){
        val fresh=readLinks(input);require("engine" !in fresh){"Engine updates must come from the original signed build"}
        require(fresh.values.all{it.available()}){"Expired component links"}
        val store=linkStore(context);val merged=downloads(context).filterKeys{it!="engine"}.toMutableMap()
        for((id,link) in fresh)if(merged[id]==null||link.expiry>merged.getValue(id).expiry)merged[id]=link
        val out=store.startWrite()
        try{
            out.write(merged.entries.joinToString("\n"){"${it.key}\t${it.value.url}\t${it.value.expiry}"}.plus("\n").toByteArray(Charsets.UTF_8));store.finishWrite(out)
        }catch(t:Throwable){store.failWrite(out);throw t}
    }
    /** Build-time synthetic speech only, no TTS model prerequisite for testing imported RVC packs. */
    fun rvcTest(context:Context):MonoAudio{
        val bytes=context.assets.open("validation/rvc-test.pcm").use{it.readBytes()}
        require(bytes.size in 96000..960000&&bytes.size%2==0)
        val b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val samples=FloatArray(bytes.size/2){b.short.toFloat()/32768f}
        require(samples.any{kotlin.math.abs(it)>.01f})
        return MonoAudio(samples,24000)
    }
}
