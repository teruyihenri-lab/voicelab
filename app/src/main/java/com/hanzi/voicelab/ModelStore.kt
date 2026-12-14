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
    fun downloads(context:Context):Map<String,Download>{
        val rows=linkedMapOf<String,Download>()
        for(name in listOf("component-downloads.tsv","engine-download.tsv")){
            val lines=runCatching{context.assets.open(name).bufferedReader().use{it.readLines()}}.getOrDefault(emptyList())
            for(line in lines.filter{it.isNotBlank()}){
                val f=line.split('\t');require(f.size==3&&f[0] in ModelComponents.ids+"engine"&&f[0] !in rows)
                val u=URI(f[1]);require(u.scheme=="https"&&u.host=="github.com"&&u.rawUserInfo==null&&u.port==-1&&u.rawQuery==null&&u.rawFragment==null&&u.path.matches(Regex("/teruyihenri-lab/voicelab/actions/runs/[0-9]+/artifacts/[0-9]+")))
                rows[f[0]]=Download(f[1],Instant.parse(f[2]))
            }
        }
        return rows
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
